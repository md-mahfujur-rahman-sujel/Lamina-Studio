CREATE TABLE moderation_audit_log (
    id UUID PRIMARY KEY,
    actor_user_id UUID NOT NULL REFERENCES users(id),
    action_type VARCHAR(64) NOT NULL,
    target_id UUID NOT NULL,
    resolution_note TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_moderation_audit_target_created
    ON moderation_audit_log (target_id, created_at DESC);
