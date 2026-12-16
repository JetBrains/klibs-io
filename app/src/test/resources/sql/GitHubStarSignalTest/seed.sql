-- repo 710001 backs one project (710001); repo 710002 backs two projects (710002, 710003).
INSERT INTO scm_owner (id, id_native, followers, updated_at, login, type, name, description, homepage,
                       twitter_handle, email, location, company)
VALUES (710001, 710001, 0, CURRENT_TIMESTAMP, 'trending-test', 'organization',
        'Trending Test', NULL, NULL, NULL, NULL, NULL, NULL);

INSERT INTO scm_repo (id, id_native, owner_id, has_gh_pages, has_issues, has_wiki, has_readme, created_ts,
                      updated_at, last_activity_ts, stars, open_issues, name, description, homepage,
                      license_key, license_name, default_branch)
VALUES (710001, 710001, 710001, false, true, false, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,
        CURRENT_TIMESTAMP, 0, 0, 'single', NULL, NULL, NULL, NULL, 'main'),
       (710002, 710002, 710001, false, true, false, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,
        CURRENT_TIMESTAMP, 0, 0, 'shared', NULL, NULL, NULL, NULL, 'main');

INSERT INTO project (id, scm_repo_id, owner_id, name, description, minimized_readme,
                     latest_version, latest_version_ts, dependent_count)
VALUES (710001, 710001, 710001, 'single', NULL, NULL, '1.0.0', CURRENT_TIMESTAMP, 0),
       (710002, 710002, 710001, 'shared-a', NULL, NULL, '1.0.0', CURRENT_TIMESTAMP, 0),
       (710003, 710002, 710001, 'shared-b', NULL, NULL, '1.0.0', CURRENT_TIMESTAMP, 0);
