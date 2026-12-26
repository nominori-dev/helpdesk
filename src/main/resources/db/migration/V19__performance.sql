-- Performance measuring (ADR-0014). Configuration only: the measurements themselves are kept in Prometheus.
-- Times are epoch milliseconds.

-- Sources being measured: a row means measuring is on.
CREATE TABLE performance_collection (
    source_id  BIGINT       PRIMARY KEY,
    started_at BIGINT       NOT NULL,
    started_by VARCHAR(100) NOT NULL,
    CONSTRAINT fk_performance_collection_source FOREIGN KEY (source_id) REFERENCES telemetry_source (id) ON DELETE CASCADE
);

-- What a report is about; its figures are calculated from Prometheus when it is opened.
CREATE TABLE performance_report (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    source_id   BIGINT       NOT NULL,
    title       VARCHAR(150) NOT NULL,
    period_from BIGINT       NOT NULL,
    period_to   BIGINT       NOT NULL,
    created_at  BIGINT       NOT NULL,
    created_by  VARCHAR(100) NOT NULL,
    CONSTRAINT fk_performance_report_source FOREIGN KEY (source_id) REFERENCES telemetry_source (id) ON DELETE CASCADE
);
CREATE INDEX idx_performance_report_source ON performance_report (source_id, created_at);
