DELETE FROM allowed_project_tags;

INSERT INTO allowed_project_tags (name, definition, positive_cues, negative_cues, synonyms)
VALUES ('http-client', NULL, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb),
       ('sdk', NULL, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb),
       ('compose', NULL, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb);
