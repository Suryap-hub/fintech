-- =====================================================================
-- FinTech Transaction Processing System - initial schema
-- Money is NUMERIC(19,2) (never floating point). Timestamps are TIMESTAMPTZ (stored in UTC).
-- Enum-like columns are VARCHAR + CHECK so invalid states cannot be written even by buggy code.
-- =====================================================================

-- ---------- Users & roles ----------
CREATE TABLE roles (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(30) NOT NULL UNIQUE
);

CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,              -- BCrypt hash, never the password
    full_name     VARCHAR(100) NOT NULL,
    phone         VARCHAR(20),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE, -- account activation / deactivation
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_users_email UNIQUE (email)
);

-- Many-to-many: a user can have several roles
CREATE TABLE user_roles (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id BIGINT NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);

-- ---------- Bank accounts ----------
-- Account numbers come from a sequence: unique by construction, no random collisions.
CREATE SEQUENCE account_number_seq START WITH 1000000000 INCREMENT BY 1;

CREATE TABLE accounts (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_number VARCHAR(20)   NOT NULL,
    user_id        BIGINT        NOT NULL REFERENCES users (id),
    type           VARCHAR(20)   NOT NULL,
    currency       VARCHAR(3)    NOT NULL,
    balance        NUMERIC(19,2) NOT NULL DEFAULT 0,
    status         VARCHAR(20)   NOT NULL,
    version        BIGINT        NOT NULL DEFAULT 0,  -- optimistic locking (JPA @Version)
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_accounts_number UNIQUE (account_number),
    CONSTRAINT ck_accounts_balance_non_negative CHECK (balance >= 0),   -- last line of defence against overdraft
    CONSTRAINT ck_accounts_type CHECK (type IN ('SAVINGS', 'CURRENT')),
    CONSTRAINT ck_accounts_currency CHECK (currency IN ('INR', 'USD', 'EUR')),
    CONSTRAINT ck_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED'))
);
CREATE INDEX idx_accounts_user_id ON accounts (user_id);

-- ---------- Transactions ----------
CREATE TABLE transactions (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reference              UUID          NOT NULL,   -- public transaction ID (internal id is never exposed)
    type                   VARCHAR(20)   NOT NULL,
    status                 VARCHAR(20)   NOT NULL,
    source_account_id      BIGINT        REFERENCES accounts (id),
    destination_account_id BIGINT        REFERENCES accounts (id),
    amount                 NUMERIC(19,2) NOT NULL,
    currency               VARCHAR(3)    NOT NULL,
    description            VARCHAR(255),
    failure_reason         VARCHAR(255),
    initiated_by           BIGINT        NOT NULL REFERENCES users (id),
    created_at             TIMESTAMPTZ   NOT NULL,
    updated_at             TIMESTAMPTZ   NOT NULL,
    completed_at           TIMESTAMPTZ,
    CONSTRAINT uq_transactions_reference UNIQUE (reference),
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transactions_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    CONSTRAINT ck_transactions_status CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCESS', 'FAILED')),
    CONSTRAINT ck_transactions_currency CHECK (currency IN ('INR', 'USD', 'EUR')),
    -- each type must reference exactly the accounts it needs
    CONSTRAINT ck_transactions_accounts CHECK (
        (type = 'DEPOSIT'    AND source_account_id IS NULL     AND destination_account_id IS NOT NULL) OR
        (type = 'WITHDRAWAL' AND source_account_id IS NOT NULL AND destination_account_id IS NULL) OR
        (type = 'TRANSFER'   AND source_account_id IS NOT NULL AND destination_account_id IS NOT NULL
                             AND source_account_id <> destination_account_id)
    )
);
-- history queries: "all transactions of account X, newest first"
CREATE INDEX idx_transactions_source_created ON transactions (source_account_id, created_at DESC);
CREATE INDEX idx_transactions_destination_created ON transactions (destination_account_id, created_at DESC);
-- risk rules: "how many transactions did user X start in the last N minutes"
CREATE INDEX idx_transactions_initiator_created ON transactions (initiated_by, created_at DESC);
-- admin filtering by status
CREATE INDEX idx_transactions_status_created ON transactions (status, created_at DESC);

-- ---------- Ledger (double-entry style) ----------
-- Every balance change is written as an immutable entry. Balance history can be audited
-- and SUM(credits) - SUM(debits) per account must equal the account balance.
CREATE TABLE transaction_entries (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id BIGINT        NOT NULL REFERENCES transactions (id),
    account_id     BIGINT        NOT NULL REFERENCES accounts (id),
    entry_type     VARCHAR(10)   NOT NULL,
    amount         NUMERIC(19,2) NOT NULL,
    balance_after  NUMERIC(19,2) NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ck_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_entries_amount_positive CHECK (amount > 0)
);
CREATE INDEX idx_entries_transaction ON transaction_entries (transaction_id);
CREATE INDEX idx_entries_account_created ON transaction_entries (account_id, created_at DESC);

-- ---------- Idempotency ----------
CREATE TABLE idempotency_keys (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT      NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(64) NOT NULL,
    operation       VARCHAR(20) NOT NULL,
    request_hash    VARCHAR(64) NOT NULL,   -- SHA-256 of the request body: same key + different body is rejected
    status          VARCHAR(20) NOT NULL,
    transaction_id  BIGINT      REFERENCES transactions (id),
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    -- the real guarantee: the same user can never store the same key twice, even under concurrency
    CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idempotency_key),
    CONSTRAINT ck_idempotency_status CHECK (status IN ('PROCESSING', 'COMPLETED'))
);
CREATE INDEX idx_idempotency_created ON idempotency_keys (created_at);

-- ---------- Risk engine output ----------
CREATE TABLE fraud_alerts (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id BIGINT       NOT NULL REFERENCES transactions (id),
    user_id        BIGINT       NOT NULL REFERENCES users (id),
    rule_code      VARCHAR(50)  NOT NULL,
    severity       VARCHAR(10)  NOT NULL,
    details        VARCHAR(500) NOT NULL,
    status         VARCHAR(20)  NOT NULL,
    reviewed_by    BIGINT       REFERENCES users (id),
    reviewed_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL,
    -- a redelivered Kafka event cannot create the same alert twice
    CONSTRAINT uq_fraud_alert_tx_rule UNIQUE (transaction_id, rule_code),
    CONSTRAINT ck_fraud_severity CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT ck_fraud_status CHECK (status IN ('OPEN', 'REVIEWED', 'DISMISSED'))
);
CREATE INDEX idx_fraud_status_created ON fraud_alerts (status, created_at DESC);
CREATE INDEX idx_fraud_user ON fraud_alerts (user_id);

-- ---------- Notifications ----------
CREATE TABLE notifications (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users (id),
    event_id   UUID         NOT NULL,
    channel    VARCHAR(10)  NOT NULL,
    title      VARCHAR(100) NOT NULL,
    message    VARCHAR(500) NOT NULL,
    is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ  NOT NULL,
    -- idempotent consumer: one notification per event, user and channel
    CONSTRAINT uq_notification_event_user_channel UNIQUE (event_id, user_id, channel),
    CONSTRAINT ck_notification_channel CHECK (channel IN ('EMAIL', 'SMS', 'IN_APP'))
);
CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at DESC);

-- ---------- Audit trail ----------
CREATE TABLE audit_logs (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id  BIGINT REFERENCES users (id) ON DELETE SET NULL,
    actor_email    VARCHAR(254),
    action         VARCHAR(50)   NOT NULL,
    entity_type    VARCHAR(50),
    entity_id      VARCHAR(64),
    details        VARCHAR(1000),
    ip_address     VARCHAR(45),
    correlation_id VARCHAR(64),
    event_id       UUID,          -- set when the entry comes from a Kafka event (de-duplication)
    created_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uq_audit_event UNIQUE (event_id)
);
CREATE INDEX idx_audit_action_created ON audit_logs (action, created_at DESC);
CREATE INDEX idx_audit_actor_created ON audit_logs (actor_user_id, created_at DESC);
CREATE INDEX idx_audit_entity ON audit_logs (entity_type, entity_id);
