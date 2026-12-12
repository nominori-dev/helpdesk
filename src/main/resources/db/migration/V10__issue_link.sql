-- External issues created for a report (GitHub/GitLab), used for two-way status sync (ADR-0006).
CREATE TABLE issue_link (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    report_id        BIGINT       NOT NULL,
    connection_id    BIGINT       NOT NULL,
    provider         VARCHAR(30)  NOT NULL,
    -- GitHub: owner/repo; GitLab: numeric project id or group/project path
    external_project VARCHAR(255) NOT NULL,
    -- GitHub issue number; GitLab issue iid
    external_number  BIGINT       NOT NULL,
    url              VARCHAR(500),
    -- OPEN or CLOSED as last seen or set by us; null when unknown
    external_state   VARCHAR(20),
    updated_at       TIMESTAMP    NOT NULL,
    CONSTRAINT uq_issue_link UNIQUE (connection_id, external_project, external_number),
    CONSTRAINT fk_issue_link_report FOREIGN KEY (report_id) REFERENCES bug_report (id) ON DELETE CASCADE,
    CONSTRAINT fk_issue_link_connection FOREIGN KEY (connection_id) REFERENCES connection (id) ON DELETE CASCADE
);
CREATE INDEX idx_issue_link_report ON issue_link (report_id);
CREATE INDEX idx_issue_link_number ON issue_link (connection_id, external_number);
