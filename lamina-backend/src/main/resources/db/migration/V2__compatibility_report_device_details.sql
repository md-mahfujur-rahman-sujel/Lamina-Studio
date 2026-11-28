ALTER TABLE theme_compatibility_reports
    ADD COLUMN manufacturer VARCHAR(120) NOT NULL DEFAULT '',
    ADD COLUMN android_version VARCHAR(32) NOT NULL DEFAULT '',
    ADD COLUMN oem_family VARCHAR(120) NOT NULL DEFAULT '';
