package io.klibs.app.indexing

import io.klibs.app.configuration.properties.IndexingConfigurationProperties
import io.klibs.app.indexing.discoverer.PackageDiscoverer
import io.klibs.app.exceptions.PackageIndexingKnownException
import io.klibs.app.service.UserRequestReportWriter
import io.klibs.app.util.normalizeGitHubLink
import io.klibs.app.util.toIndexRequest
import io.klibs.core.pckg.dto.MavenCoordinateDTO
import io.klibs.core.pckg.dto.PackageDTO
import io.klibs.core.pckg.entity.IndexingRequestEntity
import io.klibs.core.pckg.enums.IndexingRequestSource
import io.klibs.core.pckg.enums.IndexingRequestStatus
import io.klibs.core.pckg.enums.PackageIndexingErrorType
import io.klibs.core.pckg.enums.VersionType
import io.klibs.core.pckg.repository.BlacklistRepository
import io.klibs.core.pckg.repository.IndexingRequestRepository
import io.klibs.core.pckg.repository.PackageRepository
import io.klibs.core.pckg.service.MavenCoordinateService
import io.klibs.core.pckg.service.PackageService
import io.klibs.core.project.ProjectEntity
import io.klibs.core.scm.repository.ScmRepositoryEntity
import io.klibs.integration.ai.PackageDescriptionGenerator
import io.klibs.integration.maven.MavenArtifact
import io.klibs.integration.maven.delegate.KotlinToolingMetadataDelegate
import io.klibs.integration.maven.exception.MavenRateLimitedException
import io.klibs.integration.maven.service.MavenPom
import io.klibs.integration.maven.service.MavenStaticDataProvider
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.chunked
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class PackageIndexingService(
    private val discoverers: List<PackageDiscoverer>,
    private val providers: List<MavenStaticDataProvider>,
    private val gitHubIndexingService: GitHubIndexingService,
    private val projectIndexingService: ProjectIndexingService,
    private val pomIndexingService: PomIndexingService,
    private val kotlinToolingMetadataIndexingService: KotlinToolingMetadataIndexingService,
    private val packageDescriptionGenerator: PackageDescriptionGenerator,

    private val indexingRequestRepository: IndexingRequestRepository,
    private val userRequestReportWriter: UserRequestReportWriter,
    private val packageService: PackageService,
    private val packageRepository: PackageRepository,
    private val blacklistRepository: BlacklistRepository,
    private val mavenCoordinateService: MavenCoordinateService,
    private val errorHandler: PackageIndexingErrorHandler,
    private val indexingConfigurationProperties: IndexingConfigurationProperties,
    private val selfProvider: ObjectProvider<PackageIndexingService>
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun indexNewPackages() {
        logger.info("=== Starting scheduled packages indexing job ===")
        runBlocking {
            val errorChannel = Channel<Exception>(Channel.BUFFERED)
            try {
                val errorFlow = errorChannel.receiveAsFlow()
                launch {
                    errorFlow.collect { error ->
                        logger.error("Indexing error: ${error.message}", error.cause)
                    }
                    logger.info("=== Packages indexing: error flow completed ===")
                }

                supervisorScope {
                    discoverers.map { discoverer ->
                        launch(Dispatchers.IO) {
                            discoverer.discover(errorChannel = errorChannel)
                                .buffer()  // Allows the flow to emit faster than a collection
                                .chunked(size = 5)
                                .collect { newArtifacts ->
                                    if (newArtifacts.isNotEmpty()) {
                                        val indexRequests = newArtifacts.map {
                                            it.toIndexRequest(requestSource = IndexingRequestSource.SCHEDULED_DISCOVERY)
                                        }
                                        val insertedRequests = indexingRequestRepository.saveAll(indexRequests).count()
                                        logger.debug("Queued up $insertedRequests newArtifacts")
                                    }
                                }
                        }
                    }.joinAll()
                }
            } catch (ex: Exception) {
                logger.error("Unable to process all packages for indexing", ex)
            } finally {
                errorChannel.close()
            }

        }
        logger.info("=== Finished scheduled packages indexing job ===")
    }

    /**
     * Claims and processes the highest-priority pending index request, marking it FAILED
     * (incrementing its retry counter) on error.
     *
     * @return true if a request was processed, false if the queue is empty or we are rate limited.
     */
    fun processPackageQueue(): Boolean {
        val indexRequest =
            indexingRequestRepository.findFirstForIndexing(indexingConfigurationProperties.retry.maxAttempts)
        if (indexRequest == null) {
            logger.info("The package index queue is empty")
            return false
        }
        val requestId = indexRequest.idNotNull
        var outcome = Outcome.FAILED
        var errorMessage: String? = null
        try {
            if (blacklistRepository.checkPackageBanned(indexRequest.groupId, indexRequest.artifactId)) {
                errorMessage = "Artifact ${indexRequest.groupId}:${indexRequest.artifactId} is banned"
                outcome = Outcome.BANNED
            } else {
                outcome = processWithKnownErrorHandling(indexRequest)
            }
        } catch (e: MavenRateLimitedException) {
            outcome = Outcome.RATE_LIMITED
            logger.warn("Stopping the indexing queue, request id=$requestId stays pending: ${e.message}")
        } catch (e: Exception) {
            errorMessage = e.message
            logger.error("Error during claiming an indexing request: ${e.message}", e)
        } finally {
            try {
                when (outcome) {
                    Outcome.BANNED -> selfProvider.getObject().discardBannedRequest(requestId, errorMessage)
                    Outcome.SUCCESS -> {
                        userRequestReportWriter.saveSuccessReport(requestId)
                        indexingRequestRepository.deleteById(requestId)
                    }

                    Outcome.FAILED -> {
                        indexingRequestRepository.markAsFailed(
                            requestId,
                            indexingConfigurationProperties.retry.maxAttempts,
                            getNextAttemptTs(indexRequest.failedAttempts + 1),
                            errorMessage
                        )
                        userRequestReportWriter.saveFailureReportIfTerminal(requestId, errorMessage)
                    }

                    Outcome.RATE_LIMITED, Outcome.HANDLED_ERROR ->
                        indexingRequestRepository.updateStatus(requestId, IndexingRequestStatus.PENDING)
                }
            } catch (ex: Exception) {
                logger.error("Error during finalizing index request with id=$requestId: ${ex.message}", ex)
            }
        }
        return outcome != Outcome.RATE_LIMITED
    }

    private enum class Outcome { SUCCESS, FAILED, RATE_LIMITED, BANNED, HANDLED_ERROR }

    private fun processWithKnownErrorHandling(indexRequest: IndexingRequestEntity): Outcome {
        return try {
            selfProvider.getObject().processRequest(indexRequest)
            Outcome.SUCCESS
        } catch (error: PackageIndexingKnownException) {
            val isLastAttempt = indexRequest.failedAttempts + 1 >= indexingConfigurationProperties.retry.maxAttempts
            if (error.errorType.retryable && !isLastAttempt) throw error
            errorHandler.handle(indexRequest.idNotNull, error)
            Outcome.HANDLED_ERROR
        }
    }

    @Transactional
    internal fun discardBannedRequest(requestId: Long, errorMessage: String?) {
        logger.warn("Discarding banned request with id=$requestId. ${errorMessage ?: ""}")
        userRequestReportWriter.saveFailureReport(requestId, errorMessage)
        indexingRequestRepository.deleteById(requestId)
    }

    @Transactional
    internal fun processRequest(indexRequestToProcess: IndexingRequestEntity) {
        val indexRequest =
            indexingRequestRepository.updateStatus(indexRequestToProcess.idNotNull, IndexingRequestStatus.IN_PROCESS) ?: return

        val isIndividualArtifact = indexRequest.version != null
        if (isIndividualArtifact) {
            indexArtifact(indexRequest)
        } else {
            logger.error("Multi-version indexing requests are not supported")
        }
        logger.debug("Processed an indexing request for {}", indexRequest.gav())
    }

    private fun indexArtifact(indexRequest: IndexingRequestEntity) {
        var mavenArtifact = indexRequest.getMavenArtifact()

        logger.trace("Getting pom of {}", mavenArtifact)
        val provider: MavenStaticDataProvider = providers.firstOrNull { it.scraperType == mavenArtifact.scraperType }
            ?: throw IllegalArgumentException("Unknown repository id ${mavenArtifact.scraperType.name}")

        val (pom, releasedAt) =
            provider.getPomWithReleaseDate(mavenArtifact)
                ?: throw PackageIndexingKnownException(
                    errorType = PackageIndexingErrorType.MISSING_POM,
                    coordinates = MavenCoordinateDTO(
                        mavenArtifact.groupId, mavenArtifact.artifactId, mavenArtifact.version,
                    ),
                    scraperType = mavenArtifact.scraperType,
                    scmUrl = null,
                    message = "Missing POM for ${mavenArtifact.groupId}:${mavenArtifact.artifactId}:${mavenArtifact.version}",
                )

        mavenArtifact = mavenArtifact.copy(releasedAt = releasedAt)
        logger.trace("Set releasedAt for {}", mavenArtifact)

        val mavenCoordinates = MavenCoordinateDTO(pom.groupId, pom.artifactId, pom.version)
        val toolingMetadata = getKotlinToolingMetadata(mavenArtifact, provider, mavenCoordinates, pom)


        logger.trace("Indexing GitHub info of {}", mavenArtifact)
        val gitHubRepoEntity = indexGitHubInfoIfPresent(pom)

        logger.trace("Upserting a project for {}", mavenArtifact)
        val project = gitHubRepoEntity?.let {
            projectIndexingService.save(
                mavenArtifact = mavenArtifact,
                scmRepositoryEntity = it
            )
        }

        logger.trace("Persisting the package for {}", indexRequest)
        val packageDto = constructPackage(mavenArtifact, pom, toolingMetadata, project, indexRequest.reindex)
        val savedPackageId = if (indexRequest.reindex) {
            val updated = packageService.updateByCoordinates(packageDto)
                ?: error("Unable to update a non-existing artifact: $mavenArtifact")
            updated.id
        } else {
            val mavenCoordinateDto = mavenCoordinateService.resolveOrCreate(mavenCoordinates)
            packageRepository.save(packageDto.toEntity(mavenCoordinateDto)).id
        }

        logger.trace("Extracting dependencies for {}", indexRequest)
        pomIndexingService.indexDependencies(pom, requireNotNull(savedPackageId), indexRequest.reindex)
    }

    private fun getKotlinToolingMetadata(
        mavenArtifact: MavenArtifact,
        provider: MavenStaticDataProvider,
        mavenCoordinates: MavenCoordinateDTO,
        pom: MavenPom
    ): KotlinToolingMetadataDelegate {
        logger.trace("Getting tooling metadata for {}", mavenArtifact)
        val toolingMetadata = provider.getKotlinToolingMetadata(mavenArtifact)
            ?: throw PackageIndexingKnownException(
                errorType = PackageIndexingErrorType.MISSING_TOOLING_METADATA,
                coordinates = mavenCoordinates,
                scraperType = mavenArtifact.scraperType,
                scmUrl = pom.scm?.url?.let { normalizeGitHubLink(it) },
            )
        return toolingMetadata
    }

    private fun IndexingRequestEntity.getMavenArtifact(): MavenArtifact {
        return MavenArtifact(
            groupId = this.groupId,
            artifactId = this.artifactId,
            version = requireNotNull(this.version) {
                "Request's version is set to null, unable to convert to MavenArtifact: $this"
            },
            scraperType = requireNotNull(this.repo) {
                "Request's repoId is set to null, unable to convert to MavenArtifact: $this"
            },
        )
    }

    private fun indexGitHubInfoIfPresent(pom: MavenPom): ScmRepositoryEntity? {
        // TODO an older version might not have the GitHub link set, but a newer one might have it. add a check
        val (ownerLogin, name) = pomIndexingService.extractGitHubRepoInfo(pom) ?: return null
        return gitHubIndexingService.indexRepository(ownerLogin, name)
    }

    private fun constructPackage(
        mavenArtifact: MavenArtifact,
        pom: MavenPom,
        toolingMetadata: KotlinToolingMetadataDelegate,
        projectEntity: ProjectEntity?,
        reindex: Boolean
    ): PackageDTO {
        val releasedAt = requireNotNull(mavenArtifact.releasedAt) {
            "releasedAt is null for $mavenArtifact"
        }
        val resolvedDescription = resolvePackageDescription(pom, reindex, releasedAt)

        return PackageDTO(
            projectId = projectEntity?.idNotNull,
            repo = mavenArtifact.scraperType,
            groupId = pom.groupId,
            artifactId = pom.artifactId,
            version = pom.version,
            releaseTs = releasedAt,
            description = resolvedDescription.description,
            url = pom.url?.let { normalizeGitHubLink(it) },
            scmUrl = pom.scm?.url?.let { normalizeGitHubLink(it) },
            buildTool = toolingMetadata.buildSystem,
            buildToolVersion = toolingMetadata.buildSystemVersion,
            kotlinVersion = toolingMetadata.kotlinVersion,
            developers = pomIndexingService.extractDevelopers(pom),
            licenses = pomIndexingService.extractLicenses(pom),
            configuration = kotlinToolingMetadataIndexingService.toPackageConfiguration(toolingMetadata),
            generatedDescription = resolvedDescription.wasGenerated,
            descriptionGeneratedAt = resolvedDescription.generatedAt,
            versionType = VersionType.from(pom.version),
            targets = kotlinToolingMetadataIndexingService.extractTargets(toolingMetadata)
        )
    }

    private fun resolvePackageDescription(
        pom: MavenPom,
        reindex: Boolean,
        releasedAt: Instant
    ): ResolvedDescription {
        val coordinates = "${pom.groupId}:${pom.artifactId}:${pom.version}"
        val latestSavedVersion = packageRepository.findFirstByGroupIdAndArtifactIdOrderByReleaseTsDesc(
            pom.groupId, pom.artifactId
        )

        // Regenerate only for a genuinely new latest version whose predecessor had a generated
        // description. A reindex (deps/targets backfill) or an older/equal version must never
        // trigger web-search regeneration (KTL-4673).
        if (reindex ||
            latestSavedVersion == null ||
            // A fresh version can be older, for instance, if we deleted the "bugged" versions from index_request and they got discovered again
            !releasedAt.isAfter(latestSavedVersion.releaseTs) ||
            !latestSavedVersion.generatedDescription
        ) {
            return ResolvedDescription(pom.description, wasGenerated = false, generatedAt = null)
        }

        // Regen TTL guardrail: if the previous description was generated recently, carry it forward
        // instead of paying for another web-search regeneration.
        val previousGeneratedAt = latestSavedVersion.descriptionGeneratedAt
        if (previousGeneratedAt != null &&
            Duration.between(previousGeneratedAt, Instant.now()) < indexingConfigurationProperties.description.regenTtl
        ) {
            logger.info("Skipping regeneration for $coordinates; previous description generated within TTL")
            return ResolvedDescription(
                latestSavedVersion.description,
                wasGenerated = true,
                generatedAt = previousGeneratedAt
            )
        }

        return try {
            val generated = packageDescriptionGenerator.generatePackageDescription(
                pom.groupId,
                pom.artifactId,
                pom.version
            )
            logger.info("Generated new description for $coordinates because previous version had a generated description")
            ResolvedDescription(generated, wasGenerated = true, generatedAt = Instant.now())
        } catch (e: Exception) {
            logger.error("Failed to generate description for $coordinates", e)
            // Fall back to the original description
            ResolvedDescription(pom.description, wasGenerated = false, generatedAt = null)
        }
    }

    private data class ResolvedDescription(
        val description: String?,
        val wasGenerated: Boolean,
        val generatedAt: Instant?
    )

    private fun getNextAttemptTs(
        failedAttempts: Int
    ): Instant? {
        // Indexing runs every 4h, so to make sure retry will be triggered when expected, the lock duration is always set to (expected_duration - 1h)
        return when (failedAttempts) {
            1 -> Instant.now().plus(Duration.ofHours(3))    // 4h
            2 -> Instant.now().plus(Duration.ofHours(11))   // 12h
            3 -> Instant.now().plus(Duration.ofHours(24 * 4 - 1)) // 4 days
            else -> null
        }
    }

    private companion object {
        private val logger = LoggerFactory.getLogger(PackageIndexingService::class.java)
    }
}
