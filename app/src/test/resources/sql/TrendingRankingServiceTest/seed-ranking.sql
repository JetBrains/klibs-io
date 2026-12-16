-- Extends seed.sql: 710004 hidden, 710005 archived repo, 710006 never fetched; 710001 single and fresh.
INSERT INTO scm_repo (id, id_native, owner_id, has_gh_pages, has_issues, has_wiki, has_readme, created_ts,
                      updated_at, last_activity_ts, stars, open_issues, name, description, homepage,
                      license_key, license_name, default_branch, archived)
VALUES (710004, 710004, 710001, false, true, false, false, '2020-01-01', CURRENT_TIMESTAMP,
        CURRENT_TIMESTAMP, 0, 0, 'hidden', NULL, NULL, NULL, NULL, 'main', false),
       (710005, 710005, 710001, false, true, false, false, '2020-01-01', CURRENT_TIMESTAMP,
        CURRENT_TIMESTAMP, 0, 0, 'archived', NULL, NULL, NULL, NULL, 'main', true),
       (710006, 710006, 710001, false, true, false, false, '2020-01-01', CURRENT_TIMESTAMP,
        CURRENT_TIMESTAMP, 0, 0, 'unfetched', NULL, NULL, NULL, NULL, 'main', false);

INSERT INTO project (id, scm_repo_id, owner_id, name, description, minimized_readme,
                     latest_version, latest_version_ts, dependent_count)
VALUES (710004, 710004, 710001, 'hidden', NULL, NULL, '1.0.0', CURRENT_TIMESTAMP, 0),
       (710005, 710005, 710001, 'archived', NULL, NULL, '1.0.0', CURRENT_TIMESTAMP, 0),
       (710006, 710006, 710001, 'unfetched', NULL, NULL, '1.0.0', CURRENT_TIMESTAMP, 0);

INSERT INTO project_hidden (project_id, origin, reason) VALUES (710004, 'MANUAL', 'test');
