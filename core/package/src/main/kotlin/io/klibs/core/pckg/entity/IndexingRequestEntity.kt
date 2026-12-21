package io.klibs.core.pckg.entity

import io.klibs.core.pckg.enums.IndexingRequestStatus
import io.klibs.core.pckg.enums.IndexingRequestSource
import io.klibs.integration.maven.ScraperType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.SequenceGenerator
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "package_index_request")
data class IndexingRequestEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "package_index_request_id_seq")
    @SequenceGenerator(
        name = "package_index_request_id_seq",
        sequenceName = "package_index_request_id_seq",
        allocationSize = 50
    )
    @Column(name = "id")
    val id: Long? = null,

    @Column(name = "group_id", nullable = false)
    val groupId: String,

    @Column(name = "artifact_id", nullable = false)
    val artifactId: String,

    @Column(name = "version")
    val version: String?,

    @Column(name = "created_ts")
    val createdAt: Instant? = Instant.now(),

    @Column(name = "next_attempt_ts", nullable = false)
    val nextAttemptAt: Instant = Instant.EPOCH,

    @Enumerated(EnumType.STRING)
    @Column(name = "scraper_type", nullable = false)
    val repo: ScraperType,

    @Enumerated(EnumType.STRING)
    @Column(name = "request_source", nullable = false, length = 32)
    val requestSource: IndexingRequestSource = IndexingRequestSource.UNKNOWN,

    @Column(name = "reindex", nullable = false)
    val reindex: Boolean = false,

    @Column(name = "failed_attempts", nullable = false)
    val failedAttempts: Int = 0,

    @Column(name = "failed_ts")
    val failedTs: Instant? = null,

    @Column(name = "last_error_message")
    val lastErrorMessage: String? = null,

    /**
     * Status of indexing request processing.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    val status: IndexingRequestStatus = IndexingRequestStatus.PENDING,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_request_issue_id")
    val userRequestIssue: UserRequestIssueEntity? = null,
) {
    val idNotNull: Long get() = requireNotNull(id)

    fun gav(): String = "$groupId:$artifactId:$version"
}