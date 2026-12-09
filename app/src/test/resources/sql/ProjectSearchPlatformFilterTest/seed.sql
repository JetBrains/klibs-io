-- KTL-5445. Two libraries that the query `datastore` finds, both supporting Android and JVM.
--
-- androidx/datastore is stored the way the Google Maven indexer writes it: the Gradle module metadata
-- (`datastore-core-1.3.0.module`) has no JVM version attribute, so KotlinToolingMetadataDelegateStubImpl
-- turns its `jvm` and `androidJvm` variants into targets with an empty version.
-- The test rewrites that version to NULL for its second case.
--
-- multiplatform-settings is the control: the same platforms, but with versioned JVM and Android targets.
INSERT INTO public.scm_owner (
    id, id_native, followers, updated_at, login, type, name, description, homepage, twitter_handle, email, location, company
) VALUES
    (64001, 64001, 0, CURRENT_TIMESTAMP, 'androidx', 'organization', 'Android Jetpack', NULL, NULL, NULL, NULL, NULL, NULL),
    (64002, 64002, 0, CURRENT_TIMESTAMP, 'russhwolf', 'author', 'Russell Wolf', NULL, NULL, NULL, NULL, NULL, NULL);

INSERT INTO public.scm_repo (
    id_native, id, owner_id, has_gh_pages, has_issues, has_wiki, has_readme, created_ts, updated_at, last_activity_ts,
    stars, open_issues, name, description, homepage, license_key, license_name, default_branch
) VALUES
    (64001, 64001, 64001, false, true, true, true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 5000, 0, 'androidx', 'Development environment for Android Jetpack extension libraries', NULL, 'apache-2.0', 'Apache License 2.0', 'androidx-main'),
    (64002, 64002, 64002, false, true, true, true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1800, 0, 'multiplatform-settings', 'A Kotlin Multiplatform library for saving simple key-value data', NULL, 'apache-2.0', 'Apache License 2.0', 'main');

INSERT INTO public.project (id, scm_repo_id, latest_version_ts, latest_version, description, name, minimized_readme, owner_id) VALUES
    (65001, 64001, CURRENT_TIMESTAMP, '1.3.0', 'Store data asynchronously, consistently, and transactionally with DataStore', 'datastore', 'readme', 64001),
    (65002, 64002, CURRENT_TIMESTAMP, '1.3.0', 'Key-value storage for Kotlin Multiplatform, with a DataStore implementation', 'multiplatform-settings', 'readme', 64002);

INSERT INTO public.maven_coordinate (id, group_id, artifact_id, version) VALUES
    (1240000001, 'androidx.datastore', 'datastore-core', '1.3.0'),
    (1240000002, 'com.russhwolf', 'multiplatform-settings-datastore', '1.3.0')
ON CONFLICT (group_id, artifact_id, version) DO NOTHING;

INSERT INTO public.package (id, project_id, release_ts, created_at, group_id, artifact_id, version, description, url, scm_url, build_tool, build_tool_version, kotlin_version, configuration, developers, licenses, maven_coordinate_id) VALUES
    (66001, 65001, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'androidx.datastore', 'datastore-core', '1.3.0', 'Android DataStore Core', NULL, NULL, 'Gradle', '9.8.0', 'Unknown', '{}', '[]', '[{"name":"Apache License 2.0"}]', 1240000001),
    (66002, 65002, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'com.russhwolf', 'multiplatform-settings-datastore', '1.3.0', 'Multiplatform Settings DataStore', NULL, NULL, 'Gradle', '8.14', '2.2.0', '{}', '[]', '[{"name":"Apache License 2.0"}]', 1240000002);

INSERT INTO public.package_target (package_id, platform, target) VALUES
    (66001, 'COMMON', NULL),
    (66001, 'ANDROIDJVM', ''),
    (66001, 'JVM', ''),
    (66001, 'JS', NULL),
    (66001, 'WASM', NULL),
    (66001, 'NATIVE', 'ios_arm64'),
    (66001, 'NATIVE', 'ios_simulator_arm64'),
    (66001, 'NATIVE', 'macos_arm64'),
    (66001, 'NATIVE', 'linux_x64'),
    (66002, 'COMMON', NULL),
    (66002, 'ANDROIDJVM', '1.8'),
    (66002, 'JVM', '1.8'),
    (66002, 'NATIVE', 'ios_arm64');
