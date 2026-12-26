-- Key of the small JPEG shown in the file list; NULL for files without one
ALTER TABLE files ADD COLUMN thumbnail_key VARCHAR(512);
