CREATE TABLE admin_audit_log (
    id          BIGSERIAL   PRIMARY KEY,
    actor_id    UUID        NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    action      VARCHAR(60) NOT NULL,
    target_type VARCHAR(40) NOT NULL,
    target_id   TEXT        NOT NULL,
    metadata    JSONB,
    before_data JSONB,
    after_data  JSONB,
    ip_address  INET,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_actor   ON admin_audit_log(actor_id);
CREATE INDEX idx_audit_target  ON admin_audit_log(target_type, target_id);
CREATE INDEX idx_audit_created ON admin_audit_log(created_at DESC);
