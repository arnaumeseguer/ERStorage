-- Trash: deleted_at is when something was moved to the trash; NULL means it is in use.
-- Moving a folder to the trash only marks the folder: what's inside goes with it.
ALTER TABLE folders ADD COLUMN deleted_at TIMESTAMPTZ;
ALTER TABLE files ADD COLUMN deleted_at TIMESTAMPTZ;

CREATE INDEX idx_folders_deleted_at ON folders (deleted_at) WHERE deleted_at IS NOT NULL;
CREATE INDEX idx_files_deleted_at ON files (deleted_at) WHERE deleted_at IS NOT NULL;

-- Names only have to be unique among things that are not in the trash,
-- so a new "notes.txt" can be created while the old one waits in the trash.
ALTER TABLE folders DROP CONSTRAINT uq_folders_name;
ALTER TABLE files DROP CONSTRAINT uq_files_name;

CREATE UNIQUE INDEX uq_folders_name ON folders (owner_id, parent_id, name) NULLS NOT DISTINCT
    WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX uq_files_name ON files (owner_id, folder_id, name) NULLS NOT DISTINCT
    WHERE deleted_at IS NULL;
