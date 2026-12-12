-- Applications whose live telemetry can be watched (ADR-0008). Configuration only: no telemetry data and no
-- tokens are stored. OTLP push sources keep the SHA-256 hash of their viewer token.
CREATE TABLE telemetry_source (
    id                      BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id              BIGINT       NOT NULL,
    name                    VARCHAR(150) NOT NULL,
    kind                    VARCHAR(30)  NOT NULL,
    base_url                VARCHAR(500),
    service_name            VARCHAR(150),
    scrape_interval_seconds INT          NOT NULL DEFAULT 5,
    view_token_hash         VARCHAR(100),
    dashboard               TEXT,
    CONSTRAINT fk_telemetry_project FOREIGN KEY (project_id) REFERENCES project (id) ON DELETE CASCADE
);
CREATE INDEX idx_telemetry_project ON telemetry_source (project_id);
