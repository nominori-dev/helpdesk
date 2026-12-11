-- Spring Modulith event publication registry (ADR-0003), transactional outbox for pipeline events.
-- Based on schemas/v2/schema-mysql.sql shipped in spring-modulith-events-jdbc 2.2.0, with two changes:
--  * ID is BINARY(16): the JPA registry (spring-modulith-events-jpa) maps the UUID id with Hibernate,
--    which stores UUIDs as binary(16) on MySQL (the VARCHAR(36) of the JDBC schema would not match);
--  * indexes are separate statements so the script also runs on H2 in MySQL mode (tests).
-- The archive table is not needed: completion mode stays UPDATE (the default).
CREATE TABLE event_publication
(
    id                     BINARY(16)    NOT NULL,
    listener_id            VARCHAR(512)  NOT NULL,
    event_type             VARCHAR(512)  NOT NULL,
    serialized_event       VARCHAR(4000) NOT NULL,
    publication_date       TIMESTAMP(6)  NOT NULL,
    completion_date        TIMESTAMP(6)  NULL DEFAULT NULL,
    status                 VARCHAR(20),
    completion_attempts    INT,
    last_resubmission_date TIMESTAMP(6)  NULL DEFAULT NULL,
    PRIMARY KEY (id)
);

CREATE INDEX event_publication_by_completion_date_idx ON event_publication (completion_date);
