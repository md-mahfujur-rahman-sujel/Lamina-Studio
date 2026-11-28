CREATE TABLE compatibility_test_submissions (
    id UUID PRIMARY KEY,
    theme_id UUID NOT NULL REFERENCES marketplace_themes(id) ON DELETE CASCADE,
    reporter_user_id UUID NOT NULL REFERENCES users(id),
    manufacturer VARCHAR(120) NOT NULL,
    device_model VARCHAR(120) NOT NULL,
    android_version VARCHAR(32) NOT NULL,
    oem_family VARCHAR(120) NOT NULL,
    firmware_fingerprint TEXT NOT NULL,
    android_api INT NOT NULL,
    root_environment VARCHAR(40) NOT NULL,
    test_result VARCHAR(32) NOT NULL,
    tested_features_json TEXT NOT NULL,
    notes TEXT NOT NULL,
    evidence_sha256 CHAR(64) NOT NULL,
    signing_key_id VARCHAR(80) NOT NULL REFERENCES publisher_signing_keys(key_id),
    signature_base64 TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING_REVIEW',
    review_note TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_compatibility_submissions_theme_status
    ON compatibility_test_submissions (theme_id, status, created_at DESC);
