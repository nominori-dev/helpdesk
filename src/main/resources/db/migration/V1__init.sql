CREATE TABLE app_user (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE project (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    name         VARCHAR(150) NOT NULL UNIQUE,
    is_default   BOOLEAN      NOT NULL DEFAULT FALSE,
    api_key_hash VARCHAR(64)  NOT NULL
);

CREATE TABLE bug_report (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id            BIGINT       NOT NULL,
    original_project_name VARCHAR(150),
    received_at           TIMESTAMP    NOT NULL,
    title                 VARCHAR(300) NOT NULL,
    description           TEXT,
    severity              VARCHAR(20)  NOT NULL,
    app_version           VARCHAR(100),
    os                    VARCHAR(150),
    stack_trace           TEXT,
    repro_steps           TEXT,
    metadata              TEXT,
    status                VARCHAR(20)  NOT NULL,
    summary_markdown      TEXT,
    CONSTRAINT fk_report_project FOREIGN KEY (project_id) REFERENCES project (id)
);
CREATE INDEX idx_report_project_status ON bug_report (project_id, status);

CREATE TABLE pipeline_step (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id      BIGINT      NOT NULL,
    sort_order      INT         NOT NULL,
    type            VARCHAR(20) NOT NULL,
    config          TEXT        NOT NULL,
    enabled         BOOLEAN     NOT NULL DEFAULT TRUE,
    min_severity    VARCHAR(20),
    stop_on_failure BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_step_project FOREIGN KEY (project_id) REFERENCES project (id)
);

CREATE TABLE step_execution (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    report_id   BIGINT      NOT NULL,
    step_id     BIGINT,
    step_type   VARCHAR(20) NOT NULL,
    status      VARCHAR(20) NOT NULL,
    started_at  TIMESTAMP   NOT NULL,
    result_url  VARCHAR(500),
    message     TEXT,
    CONSTRAINT fk_exec_report FOREIGN KEY (report_id) REFERENCES bug_report (id)
);
