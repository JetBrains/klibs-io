-- Packages with an Android target in every state the KTL-5446 changesets look at.
INSERT INTO maven_coordinate (id, group_id, artifact_id, version)
VALUES (9201, 'io.klibs.test', 'android-null', '1.0.0'),
       (9202, 'io.klibs.test', 'android-empty', '1.0.0'),
       (9203, 'androidx.test', 'android-empty', '1.0.0'),
       (9204, 'androidx.test', 'android-null', '1.0.0'),
       (9205, 'io.klibs.test', 'android-versioned', '1.0.0'),
       (9206, 'androidx.test', 'jvm-only', '1.0.0'),
       (9207, 'androidx.test', 'already-queued', '1.0.0');

INSERT INTO package (id, scraper_type, group_id, artifact_id, version, release_ts,
                     build_tool, build_tool_version, kotlin_version, developers, licenses, generated_description,
                     maven_coordinate_id)
VALUES (9301, 'SEARCH_MAVEN', 'io.klibs.test', 'android-null', '1.0.0', CURRENT_TIMESTAMP,
        'gradle', '8.0', '2.0.0', '[]'::jsonb, '[]'::jsonb, false, 9201),
       (9302, 'CENTRAL_SONATYPE', 'io.klibs.test', 'android-empty', '1.0.0', CURRENT_TIMESTAMP,
        'gradle', '8.0', '2.0.0', '[]'::jsonb, '[]'::jsonb, false, 9202),
       (9303, 'GOOGLE_MAVEN', 'androidx.test', 'android-empty', '1.0.0', CURRENT_TIMESTAMP,
        'Gradle', '8.0', 'Unknown', '[]'::jsonb, '[]'::jsonb, false, 9203),
       (9304, 'GOOGLE_MAVEN', 'androidx.test', 'android-null', '1.0.0', CURRENT_TIMESTAMP,
        'Gradle', '8.0', 'Unknown', '[]'::jsonb, '[]'::jsonb, false, 9204),
       (9305, 'CENTRAL_SONATYPE', 'io.klibs.test', 'android-versioned', '1.0.0', CURRENT_TIMESTAMP,
        'gradle', '8.0', '2.0.0', '[]'::jsonb, '[]'::jsonb, false, 9205),
       (9306, 'GOOGLE_MAVEN', 'androidx.test', 'jvm-only', '1.0.0', CURRENT_TIMESTAMP,
        'Gradle', '8.0', 'Unknown', '[]'::jsonb, '[]'::jsonb, false, 9206),
       (9307, 'GOOGLE_MAVEN', 'androidx.test', 'already-queued', '1.0.0', CURRENT_TIMESTAMP,
        'Gradle', '8.0', 'Unknown', '[]'::jsonb, '[]'::jsonb, false, 9207);

INSERT INTO package_target (id, package_id, platform, target)
VALUES (9401, 9301, 'ANDROIDJVM', NULL),
       (9402, 9302, 'ANDROIDJVM', ''),
       (9403, 9303, 'ANDROIDJVM', ''),
       (9404, 9303, 'JVM', ''),
       (9405, 9304, 'ANDROIDJVM', NULL),
       (9406, 9305, 'ANDROIDJVM', '11'),
       (9407, 9306, 'JVM', ''),
       (9408, 9307, 'ANDROIDJVM', '');

INSERT INTO package_index_request (group_id, artifact_id, version, reindex, scraper_type)
VALUES ('androidx.test', 'already-queued', '1.0.0', FALSE, 'GOOGLE_MAVEN');
