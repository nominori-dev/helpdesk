-- Web SSH (ADR-0009). Servers an admin may open a terminal to, and who connected when. No key material: private
-- keys live in browser vaults (ADR-0007), and only the server's host-key fingerprint is kept (trust on first use).
CREATE TABLE ssh_host (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    name                 VARCHAR(150) NOT NULL,
    host                 VARCHAR(255) NOT NULL,
    port                 INT          NOT NULL DEFAULT 22,
    default_user         VARCHAR(100) NOT NULL,
    host_key_fingerprint VARCHAR(120)
);

-- Metadata only, never keystrokes or output.
CREATE TABLE ssh_session_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    username    VARCHAR(100) NOT NULL,
    host_id     BIGINT,
    host_name   VARCHAR(150) NOT NULL,
    remote_user VARCHAR(100) NOT NULL,
    client_ip   VARCHAR(64),
    started_at  TIMESTAMP    NOT NULL,
    ended_at    TIMESTAMP,
    outcome     VARCHAR(200),
    CONSTRAINT fk_ssh_log_host FOREIGN KEY (host_id) REFERENCES ssh_host (id) ON DELETE SET NULL
);
CREATE INDEX idx_ssh_log_started ON ssh_session_log (started_at);
