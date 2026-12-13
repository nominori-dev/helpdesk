-- Agent access (ADR-0011): OAuth clients registered by MCP clients (RFC 7591, public clients with PKCE) and the
-- access tokens users grant to agents. Tokens are stored as SHA-256 hashes; revoking deletes the row.
CREATE TABLE oauth_client (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    client_id     VARCHAR(64)  NOT NULL UNIQUE,
    client_name   VARCHAR(200) NOT NULL,
    redirect_uris TEXT         NOT NULL,
    created_at    TIMESTAMP    NOT NULL
);

CREATE TABLE access_token (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id               BIGINT       NOT NULL,
    name                  VARCHAR(200) NOT NULL,
    kind                  VARCHAR(20)  NOT NULL,
    client_id             BIGINT,
    token_hash            VARCHAR(64)  NOT NULL UNIQUE,
    token_hint            VARCHAR(20)  NOT NULL,
    scopes                VARCHAR(500) NOT NULL,
    project_ids           VARCHAR(2000),
    created_at            TIMESTAMP    NOT NULL,
    expires_at            TIMESTAMP,
    last_used_at          TIMESTAMP,
    refresh_hash          VARCHAR(64) UNIQUE,
    previous_refresh_hash VARCHAR(64),
    refresh_expires_at    TIMESTAMP,
    CONSTRAINT fk_access_token_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_access_token_client FOREIGN KEY (client_id) REFERENCES oauth_client (id) ON DELETE CASCADE
);
CREATE INDEX idx_access_token_user ON access_token (user_id);
