CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    role VARCHAR(32) NOT NULL DEFAULT 'USER',
    avatar_url TEXT,
    preferences_json TEXT NOT NULL DEFAULT '{}',
    suspicious_flagged BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE creator_profiles (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    handle VARCHAR(64) NOT NULL UNIQUE,
    bio TEXT NOT NULL DEFAULT '',
    portfolio_url TEXT,
    verified_creator BOOLEAN NOT NULL DEFAULT FALSE,
    total_downloads BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE publisher_signing_keys (
    key_id VARCHAR(80) PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    algorithm VARCHAR(40) NOT NULL,
    public_key_spki_base64 TEXT NOT NULL,
    key_version INT NOT NULL DEFAULT 1,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    revocation_reason TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    rotated_from_key_id VARCHAR(80)
);

CREATE TABLE marketplace_themes (
    id UUID PRIMARY KEY,
    package_id VARCHAR(120) NOT NULL UNIQUE,
    creator_id UUID NOT NULL REFERENCES users(id),
    name VARCHAR(80) NOT NULL,
    description TEXT NOT NULL,
    category VARCHAR(48) NOT NULL,
    featured BOOLEAN NOT NULL DEFAULT FALSE,
    featured_placement_tier VARCHAR(32) NOT NULL DEFAULT 'ORGANIC',
    monetization_tier VARCHAR(24) NOT NULL DEFAULT 'FREE',
    price_cents INT NOT NULL DEFAULT 0,
    requires_root BOOLEAN NOT NULL DEFAULT FALSE,
    root_review_approved BOOLEAN NOT NULL DEFAULT FALSE,
    moderation_status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED',
    download_count BIGINT NOT NULL DEFAULT 0,
    rating_avg DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    rating_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE theme_versions (
    id UUID PRIMARY KEY,
    theme_id UUID NOT NULL REFERENCES marketplace_themes(id) ON DELETE CASCADE,
    version VARCHAR(32) NOT NULL,
    schema_version INT NOT NULL,
    package_sha256 CHAR(64) NOT NULL,
    signature_base64 TEXT NOT NULL DEFAULT '',
    signature_version INT NOT NULL DEFAULT 1,
    signing_key_id VARCHAR(80) REFERENCES publisher_signing_keys(key_id),
    signature_verified BOOLEAN NOT NULL DEFAULT FALSE,
    storage_object_key TEXT NOT NULL,
    byte_size BIGINT NOT NULL,
    declared_compatibility_json TEXT NOT NULL,
    changelog TEXT NOT NULL DEFAULT '',
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    published_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE (theme_id, version)
);

CREATE TABLE theme_compatibility_reports (
    id UUID PRIMARY KEY,
    theme_id UUID NOT NULL REFERENCES marketplace_themes(id) ON DELETE CASCADE,
    device_model VARCHAR(120) NOT NULL,
    firmware_fingerprint TEXT NOT NULL,
    android_api INT NOT NULL,
    root_environment VARCHAR(40) NOT NULL,
    test_result VARCHAR(32) NOT NULL,
    known_limitations TEXT NOT NULL DEFAULT '',
    is_device_tested BOOLEAN NOT NULL DEFAULT TRUE,
    reporter_handle VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE theme_ratings (
    theme_id UUID NOT NULL REFERENCES marketplace_themes(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    stars INT NOT NULL CHECK (stars BETWEEN 1 AND 5),
    review_text TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (theme_id, user_id)
);

CREATE TABLE theme_favorites (
    theme_id UUID NOT NULL REFERENCES marketplace_themes(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (theme_id, user_id)
);

CREATE TABLE moderation_reports (
    id UUID PRIMARY KEY,
    theme_id UUID NOT NULL REFERENCES marketplace_themes(id) ON DELETE CASCADE,
    reporter_user_id UUID NOT NULL REFERENCES users(id),
    report_type VARCHAR(40) NOT NULL,
    details TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    resolution_note TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
