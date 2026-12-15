package io.klibs.app.indexing

import BaseUnitWithDbLayerTest
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.jdbc.Sql
import org.yaml.snakeyaml.Yaml

/**
 * KTL-5446: the Liquibase changesets that queue re-indexing of packages whose Android target has no version.
 * Liquibase applies them to the empty test database at startup, so the test runs their SQL again on seeded rows.
 */
class EnqueueAndroidJvmTargetReindexMigrationTest : BaseUnitWithDbLayerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @Sql("classpath:/sql/EnqueueAndroidJvmTargetReindexMigrationTest/seed.sql")
    fun `changesets queue a reindex for Android targets without a version, including GOOGLE_MAVEN packages`() {
        changesetSql().forEach { jdbcTemplate.execute(it) }

        val queued = jdbcTemplate.query(
            """
            SELECT group_id, artifact_id, reindex, scraper_type FROM package_index_request
            ORDER BY group_id, artifact_id
            """.trimIndent()
        ) { rs, _ ->
            listOf(
                rs.getString("group_id") + ":" + rs.getString("artifact_id"),
                rs.getBoolean("reindex").toString(),
                rs.getString("scraper_type"),
            ).joinToString(" ")
        }

        assertEquals(
            listOf(
                "androidx.test:already-queued false GOOGLE_MAVEN",
                "androidx.test:android-empty true GOOGLE_MAVEN",
                "androidx.test:android-null true GOOGLE_MAVEN",
                "io.klibs.test:android-empty true CENTRAL_SONATYPE",
                "io.klibs.test:android-null true CENTRAL_SONATYPE",
            ),
            queued
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun changesetSql(): List<String> {
        val resource = "/db/migration/2026-Q4/2026-12-11_enqueue_androidjvm_null_target_reindex.yml"
        val yaml = requireNotNull(javaClass.getResource(resource)) { "Missing $resource" }.readText()
        val changeLog = Yaml().load<Map<String, Any>>(yaml)["databaseChangeLog"] as List<Map<String, Any>>
        val changeSets = changeLog.map { it["changeSet"] as Map<String, Any> }
        assertEquals(
            listOf(
                "KTL-5446 enqueue androidjvm null target packages for reindex",
                "KTL-5446 enqueue androidjvm empty target packages for reindex",
                "KTL-5446 enqueue google maven androidjvm packages for reindex",
            ),
            changeSets.map { it["id"] }
        )
        return changeSets.flatMap { changeSet ->
            (changeSet["changes"] as List<Map<String, Any>>).map { change ->
                (change["sql"] as Map<String, Any>)["sql"] as String
            }
        }
    }
}
