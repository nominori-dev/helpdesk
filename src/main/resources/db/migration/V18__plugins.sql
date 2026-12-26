-- Plugins (ADR-0013): external services that add connection types, pipeline actions and UI. The manifest is stored as
-- the admin approved it. The API token is kept as a SHA-256 hash, the signing secret encrypted.
CREATE TABLE plugin (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    plugin_key     VARCHAR(40)  NOT NULL UNIQUE,
    base_url       VARCHAR(500) NOT NULL,
    manifest       TEXT         NOT NULL,
    -- comma-separated project ids; null means every project
    project_ids    VARCHAR(2000),
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    token_hash     VARCHAR(64)  NOT NULL UNIQUE,
    token_hint     VARCHAR(20)  NOT NULL,
    signing_secret VARCHAR(255) NOT NULL,
    installed_at   TIMESTAMP    NOT NULL,
    last_error     VARCHAR(500),
    last_error_at  TIMESTAMP    NULL
);

-- <plugin key>/<type key> of connections and steps whose type is PLUGIN
ALTER TABLE connection ADD COLUMN plugin_type VARCHAR(100);
ALTER TABLE pipeline_step ADD COLUMN plugin_type VARCHAR(100);
ALTER TABLE step_execution ADD COLUMN step_label VARCHAR(150);
