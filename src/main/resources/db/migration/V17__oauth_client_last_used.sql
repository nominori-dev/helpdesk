-- When a client last got or refreshed tokens: MCP clients keep their client_id, so a client that was in use is kept
-- long after its grant ended (ADR-0011).
ALTER TABLE oauth_client ADD COLUMN last_used_at TIMESTAMP NULL;
UPDATE oauth_client SET last_used_at = CURRENT_TIMESTAMP
WHERE id IN (SELECT client_id FROM access_token WHERE client_id IS NOT NULL);
