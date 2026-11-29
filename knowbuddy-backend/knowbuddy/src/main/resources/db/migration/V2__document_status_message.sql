-- Why a document failed, or a note about partial indexing (e.g. "indexed the first 50,000 of 412,330 rows")
ALTER TABLE documents ADD COLUMN IF NOT EXISTS status_message VARCHAR(1000);
