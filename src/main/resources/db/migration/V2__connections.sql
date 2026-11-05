CREATE TABLE connection (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(150) NOT NULL UNIQUE,
    type        VARCHAR(30)  NOT NULL,
    description VARCHAR(255),
    config      TEXT         NOT NULL
);

ALTER TABLE pipeline_step ADD COLUMN connection_id BIGINT;
ALTER TABLE pipeline_step ADD CONSTRAINT fk_step_connection FOREIGN KEY (connection_id) REFERENCES connection (id);
