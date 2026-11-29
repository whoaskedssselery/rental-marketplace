CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    display_name VARCHAR(160) NOT NULL,
    phone VARCHAR(32),
    password_hash VARCHAR(100) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    password_change_required BOOLEAN NOT NULL DEFAULT TRUE,
    failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uq_app_user_email_lower ON app_user (lower(email));

CREATE TABLE app_user_role (
    user_id UUID NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL CHECK (role IN ('RENTER', 'OWNER', 'ADMIN')),
    PRIMARY KEY (user_id, role)
);

CREATE TABLE refresh_session (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    replaced_by UUID,
    user_agent VARCHAR(500),
    ip_address VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ
);

CREATE INDEX idx_refresh_user ON refresh_session (user_id);
CREATE INDEX idx_refresh_expires ON refresh_session (expires_at);

CREATE TABLE rental_listing (
    id UUID PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    category VARCHAR(50) NOT NULL,
    price_per_day NUMERIC(10, 2) NOT NULL CHECK (price_per_day > 0),
    owner_id UUID NOT NULL REFERENCES app_user (id),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_listing_owner ON rental_listing (owner_id);
CREATE INDEX idx_listing_category ON rental_listing (category);
CREATE INDEX idx_listing_title_lower ON rental_listing (lower(title));

CREATE TABLE rental_request (
    id UUID PRIMARY KEY,
    request_number VARCHAR(100) NOT NULL UNIQUE,
    listing_id UUID NOT NULL REFERENCES rental_listing (id),
    renter_id UUID NOT NULL REFERENCES app_user (id),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    rental_days INTEGER NOT NULL CHECK (rental_days > 0),
    status VARCHAR(32) NOT NULL
        CHECK (status IN ('NEW', 'CONFIRMED', 'ACTIVE', 'COMPLETED', 'CANCELLED', 'REJECTED')),
    total_price NUMERIC(10, 2) NOT NULL CHECK (total_price > 0),
    deposit_paid BOOLEAN NOT NULL DEFAULT FALSE,
    priority_level VARCHAR(32) NOT NULL
        CHECK (priority_level IN ('URGENT', 'HIGH', 'NORMAL', 'LOW', 'NOT_APPLICABLE')),
    pickup_location VARCHAR(200),
    renter_comment VARCHAR(1000),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    archived_at TIMESTAMPTZ,
    archived_by UUID REFERENCES app_user (id),
    created_by UUID REFERENCES app_user (id),
    updated_by UUID REFERENCES app_user (id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT chk_request_dates CHECK (end_date > start_date),
    CONSTRAINT no_overlapping_active_requests EXCLUDE USING gist (
        listing_id WITH =,
        daterange(start_date, end_date) WITH &&
    ) WHERE (status IN ('NEW', 'CONFIRMED', 'ACTIVE') AND NOT archived)
);

CREATE INDEX idx_request_listing ON rental_request (listing_id);
CREATE INDEX idx_request_renter ON rental_request (renter_id);
CREATE INDEX idx_request_status ON rental_request (status);
CREATE INDEX idx_request_priority ON rental_request (priority_level);
CREATE INDEX idx_request_archived ON rental_request (archived);
CREATE INDEX idx_request_start_date ON rental_request (start_date);
CREATE INDEX idx_request_total_price ON rental_request (total_price);
CREATE INDEX idx_request_number_lower ON rental_request (lower(request_number));

CREATE TABLE request_tag (
    request_id UUID NOT NULL REFERENCES rental_request (id) ON DELETE CASCADE,
    tag VARCHAR(50) NOT NULL,
    PRIMARY KEY (request_id, tag)
);

CREATE INDEX idx_request_tag_value ON request_tag (tag);

CREATE TABLE request_note (
    id UUID PRIMARY KEY,
    request_id UUID NOT NULL REFERENCES rental_request (id) ON DELETE CASCADE,
    author_id UUID NOT NULL REFERENCES app_user (id),
    body VARCHAR(4000) NOT NULL,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_note_request ON request_note (request_id, pinned DESC, created_at DESC);

CREATE TABLE audit_event (
    id UUID PRIMARY KEY,
    actor_id UUID,
    actor_email VARCHAR(254),
    event_type VARCHAR(80) NOT NULL,
    entity_type VARCHAR(80),
    entity_id UUID,
    summary VARCHAR(1000) NOT NULL,
    correlation_id VARCHAR(100),
    ip_address VARCHAR(64),
    user_agent VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL,
    details_json TEXT
);

CREATE INDEX idx_audit_occurred ON audit_event (occurred_at DESC);
CREATE INDEX idx_audit_actor ON audit_event (lower(actor_email));
CREATE INDEX idx_audit_event_type ON audit_event (event_type);
CREATE INDEX idx_audit_entity ON audit_event (entity_type, entity_id);
