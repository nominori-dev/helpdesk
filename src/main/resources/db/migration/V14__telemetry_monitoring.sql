-- Background monitoring of telemetry sources (ADR-0010). A monitored source is watched by the backend itself,
-- without a viewer: its recent logs are kept in memory for agents (MCP) and future automatic reports. Pulled
-- sources need a credential for that, stored encrypted (SecretCipher), never returned by the API.
ALTER TABLE telemetry_source ADD COLUMN monitored BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE telemetry_source ADD COLUMN monitor_credential VARCHAR(8192);
