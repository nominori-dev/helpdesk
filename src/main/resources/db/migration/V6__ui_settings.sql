-- Opaque per-user UI settings owned by the frontend (ADR-0004); JSON object stored as text, NULL = {}.
ALTER TABLE app_user ADD COLUMN ui_settings TEXT;
