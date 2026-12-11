-- Default ordering of the paged report list (newest first, id as tie-breaker).
CREATE INDEX idx_report_received ON bug_report (received_at, id);
