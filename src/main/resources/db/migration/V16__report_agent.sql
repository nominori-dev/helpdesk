-- Reports created by AI agents over MCP (ADR-0011) record which agent created them and for which user,
-- e.g. 'Claude Code (alice)'. Reports from the public API or the web UI leave it empty.
ALTER TABLE bug_report ADD COLUMN created_by_agent VARCHAR(250);
