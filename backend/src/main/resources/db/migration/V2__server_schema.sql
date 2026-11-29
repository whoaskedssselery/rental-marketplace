-- Развитие схемы КР №1 до серверной: UUID, аудит, refresh-сессии, версии, архив.
-- Данные из таблиц КР №1 переносятся в новые таблицы, после чего старые удаляются.

-- Имя ограничения КР №1 переиспользуется новой таблицей заявок.
ALTER TABLE rental_requests DROP CONSTRAINT no_overlapping_active_requests;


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

-- ===== Перенос данных КР №1 =====

CREATE TEMPORARY TABLE user_map ON COMMIT DROP AS
    SELECT id AS old_id, gen_random_uuid() AS new_id FROM users;
CREATE TEMPORARY TABLE listing_map ON COMMIT DROP AS
    SELECT id AS old_id, gen_random_uuid() AS new_id FROM listings;
CREATE TEMPORARY TABLE request_map ON COMMIT DROP AS
    SELECT id AS old_id, gen_random_uuid() AS new_id FROM rental_requests;

-- Пароли настольного клиента хранятся в другом формате, поэтому вход по ним невозможен:
-- администратор выдаёт временный пароль через «Сбросить пароль».
INSERT INTO app_user (id, email, display_name, phone, password_hash, enabled,
                      password_change_required, created_at, updated_at)
SELECT m.new_id, lower(u.email), u.full_name, u.phone, '!', TRUE, TRUE, u.created_at, u.created_at
FROM users u JOIN user_map m ON m.old_id = u.id;

INSERT INTO app_user_role (user_id, role)
SELECT m.new_id, u.role FROM users u JOIN user_map m ON m.old_id = u.id;

INSERT INTO rental_listing (id, code, title, description, category, price_per_day, owner_id,
                            active, created_at, updated_at)
SELECT m.new_id, 'OBJ-' || lpad(l.id::text, 4, '0'), l.title, l.description, l.category,
       l.price_per_day, o.new_id, l.available, l.created_at, l.created_at
FROM listings l
JOIN listing_map m ON m.old_id = l.id
JOIN user_map o ON o.old_id = l.owner_id;

-- Приоритет рассчитывается по тем же правилам, что и в PriorityCalculator (залог не внесён).
INSERT INTO rental_request (id, request_number, listing_id, renter_id, start_date, end_date,
                            rental_days, status, total_price, priority_level, created_at, updated_at)
SELECT m.new_id, 'REQ-KR1-' || lpad(r.id::text, 4, '0'), l.new_id, u.new_id, r.start_date, r.end_date,
       r.end_date - r.start_date, r.status, r.total_price,
       CASE
           WHEN r.status IN ('COMPLETED', 'CANCELLED', 'REJECTED') THEN 'NOT_APPLICABLE'
           WHEN r.status = 'ACTIVE' AND r.end_date - CURRENT_DATE <= 1 THEN 'HIGH'
           WHEN r.status = 'ACTIVE' THEN 'NORMAL'
           WHEN r.start_date - CURRENT_DATE <= 3 THEN 'URGENT'
           WHEN r.start_date - CURRENT_DATE <= 7 THEN 'HIGH'
           ELSE 'NORMAL'
       END,
       r.created_at, r.created_at
FROM rental_requests r
JOIN request_map m ON m.old_id = r.id
JOIN listing_map l ON l.old_id = r.listing_id
JOIN user_map u ON u.old_id = r.renter_id;

-- Отзывы КР №1 сохраняются как заметки к заявкам.
INSERT INTO request_note (id, request_id, author_id, body, pinned, created_at, updated_at)
SELECT gen_random_uuid(), m.new_id, u.new_id,
       'Отзыв, оценка ' || v.rating || '/5. ' || coalesce(v.comment, ''), FALSE, v.created_at, v.created_at
FROM reviews v
JOIN rental_requests r ON r.id = v.request_id
JOIN request_map m ON m.old_id = r.id
JOIN user_map u ON u.old_id = r.renter_id;

DROP TABLE reviews;
DROP TABLE rental_requests;
DROP TABLE listings;
DROP TABLE users;
