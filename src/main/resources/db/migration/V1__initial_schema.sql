-- FinLedger schema, version 1.
-- Money is NUMERIC(19,2) in Indian rupees. All timestamps are TIMESTAMPTZ (stored in UTC).

-- ---------------------------------------------------------------------------
-- Users
-- ---------------------------------------------------------------------------
CREATE TABLE users (
    id                    BIGSERIAL    PRIMARY KEY,
    email                 VARCHAR(254) NOT NULL,
    full_name             VARCHAR(100) NOT NULL,
    password_hash         VARCHAR(100) NOT NULL,
    role                  VARCHAR(20)  NOT NULL,
    enabled               BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_login_attempts INTEGER      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version               BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_users_role CHECK (role IN ('USER', 'ADMIN'))
);

-- ---------------------------------------------------------------------------
-- Chart of accounts
--   ASSET accounts increase with a DEBIT, LIABILITY accounts increase with a CREDIT.
--   balance is always expressed in the account's normal direction and never negative.
-- ---------------------------------------------------------------------------
CREATE TABLE accounts (
    id         BIGSERIAL     PRIMARY KEY,
    code       VARCHAR(40)   NOT NULL,
    name       VARCHAR(100)  NOT NULL,
    type       VARCHAR(20)   NOT NULL,
    owner_id   BIGINT        REFERENCES users (id),
    balance    NUMERIC(19,2) NOT NULL DEFAULT 0,
    currency   VARCHAR(3)    NOT NULL DEFAULT 'INR',
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version    BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT uq_accounts_code UNIQUE (code),
    CONSTRAINT uq_accounts_owner UNIQUE (owner_id),
    CONSTRAINT ck_accounts_type CHECK (type IN ('ASSET', 'LIABILITY')),
    CONSTRAINT ck_accounts_balance_non_negative CHECK (balance >= 0)
);

-- System accounts. Customer wallets are created when a user registers.
INSERT INTO accounts (code, name, type) VALUES
    ('SYS-BANK',     'Settlement bank account', 'ASSET'),
    ('SYS-CLEARING', 'Payments clearing (in transit)', 'LIABILITY');

-- ---------------------------------------------------------------------------
-- Deposits (funds credited to a customer wallet by an administrator)
-- ---------------------------------------------------------------------------
CREATE SEQUENCE deposit_reference_seq START WITH 100001;

CREATE TABLE deposits (
    id              BIGSERIAL     PRIMARY KEY,
    reference       VARCHAR(30)   NOT NULL,
    account_id      BIGINT        NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19,2) NOT NULL,
    note            VARCHAR(200),
    idempotency_key VARCHAR(64)   NOT NULL,
    created_by      BIGINT        NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_deposits_reference UNIQUE (reference),
    CONSTRAINT uq_deposits_idempotency UNIQUE (created_by, idempotency_key),
    CONSTRAINT ck_deposits_amount CHECK (amount > 0)
);

-- ---------------------------------------------------------------------------
-- Payments
-- ---------------------------------------------------------------------------
CREATE SEQUENCE payment_reference_seq START WITH 100001;

CREATE TABLE payments (
    id              BIGSERIAL     PRIMARY KEY,
    reference       VARCHAR(30)   NOT NULL,
    user_id         BIGINT        NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(64)   NOT NULL,
    payee_name      VARCHAR(100)  NOT NULL,
    payee_account   VARCHAR(34)   NOT NULL,
    amount          NUMERIC(19,2) NOT NULL,
    currency        VARCHAR(3)    NOT NULL DEFAULT 'INR',
    description     VARCHAR(200),
    status          VARCHAR(20)   NOT NULL,
    failure_reason  VARCHAR(200),
    settled_amount  NUMERIC(19,2),
    settled_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version         BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT uq_payments_reference UNIQUE (reference),
    CONSTRAINT uq_payments_idempotency UNIQUE (user_id, idempotency_key),
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_status CHECK (status IN ('PROCESSING', 'SETTLED', 'CANCELLED', 'FAILED')),
    CONSTRAINT ck_payments_settled CHECK (status <> 'SETTLED' OR (settled_amount IS NOT NULL AND settled_at IS NOT NULL))
);
CREATE INDEX ix_payments_user_created ON payments (user_id, created_at DESC);
CREATE INDEX ix_payments_status ON payments (status);
CREATE INDEX ix_payments_created ON payments (created_at);

-- ---------------------------------------------------------------------------
-- General ledger: journal entries (header) and journal lines (debits and credits)
-- ---------------------------------------------------------------------------
CREATE TABLE journal_entries (
    id               BIGSERIAL    PRIMARY KEY,
    entry_type       VARCHAR(30)  NOT NULL,
    source_id        BIGINT       NOT NULL,
    source_reference VARCHAR(30)  NOT NULL,
    description      VARCHAR(200) NOT NULL,
    created_by       BIGINT       REFERENCES users (id),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_journal_type CHECK (entry_type IN ('DEPOSIT', 'PAYMENT', 'PAYMENT_REVERSAL', 'SETTLEMENT')),
    -- One posting of each kind per business document: a payment can only ever be
    -- debited once, reversed once and settled once, even if a request is retried.
    CONSTRAINT uq_journal_source UNIQUE (entry_type, source_id)
);
CREATE INDEX ix_journal_entries_created ON journal_entries (created_at);
CREATE INDEX ix_journal_entries_reference ON journal_entries (source_reference);

CREATE TABLE journal_lines (
    id            BIGSERIAL     PRIMARY KEY,
    entry_id      BIGINT        NOT NULL REFERENCES journal_entries (id),
    account_id    BIGINT        NOT NULL REFERENCES accounts (id),
    direction     VARCHAR(6)    NOT NULL,
    amount        NUMERIC(19,2) NOT NULL,
    balance_after NUMERIC(19,2) NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_journal_lines_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_journal_lines_amount CHECK (amount > 0),
    CONSTRAINT ck_journal_lines_balance CHECK (balance_after >= 0)
);
CREATE INDEX ix_journal_lines_entry ON journal_lines (entry_id);
CREATE INDEX ix_journal_lines_account ON journal_lines (account_id, id);

-- Database-level guarantee of double entry: at COMMIT every journal entry must have
-- at least two lines and equal debit and credit totals, otherwise the transaction fails.
CREATE FUNCTION check_journal_entry_balanced() RETURNS trigger AS $$
DECLARE
    total_debit  NUMERIC(19,2);
    total_credit NUMERIC(19,2);
    line_count   INTEGER;
BEGIN
    SELECT COALESCE(SUM(amount) FILTER (WHERE direction = 'DEBIT'), 0),
           COALESCE(SUM(amount) FILTER (WHERE direction = 'CREDIT'), 0),
           COUNT(*)
      INTO total_debit, total_credit, line_count
      FROM journal_lines
     WHERE entry_id = NEW.entry_id;
    IF line_count < 2 OR total_debit <> total_credit THEN
        RAISE EXCEPTION 'Journal entry % is unbalanced: debits %, credits %, lines %',
            NEW.entry_id, total_debit, total_credit, line_count;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_journal_entry_balanced
    AFTER INSERT ON journal_lines
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_journal_entry_balanced();

-- The ledger is append-only: corrections are made with new (reversal) entries.
CREATE FUNCTION reject_ledger_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The ledger is append-only: % on % is not allowed', TG_OP, TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_entries_immutable BEFORE UPDATE OR DELETE ON journal_entries
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER trg_journal_lines_immutable BEFORE UPDATE OR DELETE ON journal_lines
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();

-- ---------------------------------------------------------------------------
-- Reconciliation of bank settlement files
-- ---------------------------------------------------------------------------
CREATE TABLE reconciliation_runs (
    id              BIGSERIAL    PRIMARY KEY,
    file_name       VARCHAR(255) NOT NULL,
    file_hash       VARCHAR(64)  NOT NULL,
    reprocess_of    BIGINT       REFERENCES reconciliation_runs (id),
    uploaded_by     BIGINT       NOT NULL REFERENCES users (id),
    total_rows      INTEGER      NOT NULL,
    matched         INTEGER      NOT NULL,
    already_settled INTEGER      NOT NULL,
    mismatched      INTEGER      NOT NULL,
    not_found       INTEGER      NOT NULL,
    duplicates      INTEGER      NOT NULL,
    invalid         INTEGER      NOT NULL,
    invalid_state   INTEGER      NOT NULL,
    missing_in_file INTEGER      NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_reconciliation_runs_hash ON reconciliation_runs (file_hash);
CREATE INDEX ix_reconciliation_runs_created ON reconciliation_runs (created_at);

CREATE TABLE reconciliation_records (
    id              BIGSERIAL     PRIMARY KEY,
    run_id          BIGINT        NOT NULL REFERENCES reconciliation_runs (id),
    line_number     INTEGER,
    reference       VARCHAR(64),
    reported_amount NUMERIC(19,2),
    expected_amount NUMERIC(19,2),
    payment_id      BIGINT        REFERENCES payments (id),
    outcome         VARCHAR(30)   NOT NULL,
    message         VARCHAR(200)  NOT NULL,
    review_status   VARCHAR(20)   NOT NULL,
    review_note     VARCHAR(500),
    reviewed_by     BIGINT        REFERENCES users (id),
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_reconciliation_outcome CHECK (outcome IN ('MATCHED', 'ALREADY_SETTLED', 'AMOUNT_MISMATCH',
        'NOT_FOUND', 'DUPLICATE_IN_FILE', 'INVALID_ROW', 'INVALID_STATE', 'MISSING_IN_FILE')),
    CONSTRAINT ck_reconciliation_review CHECK (review_status IN ('NOT_REQUIRED', 'OPEN', 'RESOLVED'))
);
CREATE INDEX ix_reconciliation_records_run ON reconciliation_records (run_id, id);
CREATE INDEX ix_reconciliation_records_review ON reconciliation_records (review_status);
CREATE INDEX ix_reconciliation_records_payment ON reconciliation_records (payment_id);

-- ---------------------------------------------------------------------------
-- Transactional outbox: events written in the same transaction as the ledger change
-- ---------------------------------------------------------------------------
CREATE TABLE outbox_events (
    event_id   VARCHAR(100) PRIMARY KEY,
    event_type VARCHAR(40)  NOT NULL,
    payload    TEXT         NOT NULL,
    attempts   INTEGER      NOT NULL DEFAULT 0,
    sent       BOOLEAN      NOT NULL DEFAULT FALSE,
    due        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_outbox_pending ON outbox_events (due) WHERE NOT sent;
