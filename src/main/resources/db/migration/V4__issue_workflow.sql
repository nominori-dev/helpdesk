ALTER TABLE bug_report ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'API';
ALTER TABLE bug_report ADD COLUMN workflow_status VARCHAR(20) NOT NULL DEFAULT 'OPEN';
CREATE INDEX idx_report_project_workflow ON bug_report (project_id, workflow_status);
