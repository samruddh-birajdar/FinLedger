# FinLedger — Database design and data dictionary

**Source of truth:** `src/main/resources/db/migration/V1__initial_schema.sql`, the only Flyway migration in the repository. Every table, column, constraint, index and trigger below is copied from that file. The ER diagram is **Fig. 6** (`documentation/diagrams/svg/05-er-diagram.svg`).

**DBMS:** PostgreSQL 16. Tests run on PostgreSQL 16 (Testcontainers), local runs use the `postgres:16` image (Docker Compose), and the hosted copy uses Render PostgreSQL 16.

---

## 1. Conventions

| Convention | Rule in the schema | Reason |
|---|---|---|
| Money | `NUMERIC(19,2)`, Indian rupees | Exact decimal arithmetic: no floating-point rounding errors |
| Time | `TIMESTAMPTZ`, stored in UTC | One unambiguous instant; reports convert to Asia/Kolkata (IST) |
| Keys | `BIGSERIAL` surrogate primary keys | Stable, compact, never reused |
| Business references | `PAY-100001…` and `DEP-100001…` from the sequences `payment_reference_seq` and `deposit_reference_seq` (both start at 100001) | Human-readable numbers for customers, the bank file and support |
| Enumerations | `VARCHAR` + `CHECK (… IN (…))` | Readable values; the database rejects invalid states |
| Optimistic version | `version BIGINT` on `users`, `accounts`, `payments` | Hibernate `@Version`: detects lost updates (`CONCURRENT_UPDATE`, HTTP 409) |

---

## 2. Data dictionary

Abbreviations: **PK** primary key · **FK** foreign key · **UK** unique · **NN** NOT NULL.

### 2.1 `users`: registered customers and administrators

| Column | Type | Null | Default | Description |
|---|---|---|---|---|
| `id` | BIGSERIAL | NN | auto | PK |
| `email` | VARCHAR(254) | NN | | UK `uq_users_email`; must be lower case (`ck_users_email_lower`) |
| `full_name` | VARCHAR(100) | NN | | Display name |
| `password_hash` | VARCHAR(100) | NN | | BCrypt hash; the password itself is never stored |
| `role` | VARCHAR(20) | NN | | `USER` or `ADMIN` (`ck_users_role`) |
| `enabled` | BOOLEAN | NN | TRUE | A disabled user cannot sign in, and their current session is ended |
| `failed_login_attempts` | INTEGER | NN | 0 | Reset on successful login |
| `locked_until` | TIMESTAMPTZ | yes | | Set for 15 minutes after 5 failed logins |
| `created_at`, `updated_at` | TIMESTAMPTZ | NN | now() | Audit timestamps |
| `version` | BIGINT | NN | 0 | Optimistic lock |

### 2.2 `accounts`: chart of accounts

| Column | Type | Null | Default | Description |
|---|---|---|---|---|
| `id` | BIGSERIAL | NN | auto | PK |
| `code` | VARCHAR(40) | NN | | UK: `SYS-BANK`, `SYS-CLEARING` or `WALLET-<userId>` |
| `name` | VARCHAR(100) | NN | | e.g. "Wallet of Asha Rao" |
| `type` | VARCHAR(20) | NN | | `ASSET` or `LIABILITY` |
| `owner_id` | BIGINT | yes | | FK → `users.id`; UK (at most one wallet per user); NULL for system accounts |
| `balance` | NUMERIC(19,2) | NN | 0 | Balance in the account's normal direction; `CHECK (balance >= 0)` |
| `currency` | VARCHAR(3) | NN | 'INR' | |
| `created_at` | TIMESTAMPTZ | NN | now() | |
| `version` | BIGINT | NN | 0 | Optimistic lock |

The migration inserts the two system accounts: `SYS-BANK` ("Settlement bank account", ASSET) and `SYS-CLEARING` ("Payments clearing (in transit)", LIABILITY). Each wallet is created by `LedgerService.openWallet` when a user registers.

### 2.3 `deposits`: money credited to a wallet by an administrator

| Column | Type | Null | Description |
|---|---|---|---|
| `id` | BIGSERIAL | NN | PK |
| `reference` | VARCHAR(30) | NN | UK, `DEP-100001…` |
| `account_id` | BIGINT | NN | FK → `accounts.id` (the wallet) |
| `amount` | NUMERIC(19,2) | NN | `CHECK (amount > 0)` |
| `note` | VARCHAR(200) | yes | Optional comment |
| `idempotency_key` | VARCHAR(64) | NN | UK together with `created_by` |
| `created_by` | BIGINT | NN | FK → `users.id` (the administrator) |
| `created_at` | TIMESTAMPTZ | NN | default now() |

### 2.4 `payments`: outgoing payments from a wallet to an external payee

| Column | Type | Null | Description |
|---|---|---|---|
| `id` | BIGSERIAL | NN | PK |
| `reference` | VARCHAR(30) | NN | UK, `PAY-100001…`; the bank's settlement file reports this reference |
| `user_id` | BIGINT | NN | FK → `users.id` |
| `idempotency_key` | VARCHAR(64) | NN | UK `uq_payments_idempotency (user_id, idempotency_key)` |
| `payee_name` | VARCHAR(100) | NN | |
| `payee_account` | VARCHAR(34) | NN | 6–34 letters or digits, stored in upper case |
| `amount` | NUMERIC(19,2) | NN | `CHECK (amount > 0)`; the API also enforces ₹0.01 – ₹1,00,00,000 with at most 2 decimals |
| `currency` | VARCHAR(3) | NN | default 'INR' |
| `description` | VARCHAR(200) | yes | |
| `status` | VARCHAR(20) | NN | `PROCESSING`, `SETTLED`, `CANCELLED` or `FAILED` |
| `failure_reason` | VARCHAR(200) | yes | e.g. "Insufficient funds" |
| `settled_amount` | NUMERIC(19,2) | yes | Amount the bank reported |
| `settled_at` | TIMESTAMPTZ | yes | |
| `created_at`, `updated_at` | TIMESTAMPTZ | NN | default now() |
| `version` | BIGINT | NN | Optimistic lock |

`ck_payments_settled` requires that a `SETTLED` payment always has both `settled_amount` and `settled_at`.

### 2.5 `journal_entries`: header of each posting in the general ledger

| Column | Type | Null | Description |
|---|---|---|---|
| `id` | BIGSERIAL | NN | PK |
| `entry_type` | VARCHAR(30) | NN | `DEPOSIT`, `PAYMENT`, `PAYMENT_REVERSAL` or `SETTLEMENT` |
| `source_id` | BIGINT | NN | id of the business document: `deposits.id` for DEPOSIT, `payments.id` otherwise. A logical reference with no FK constraint, because it points at two tables |
| `source_reference` | VARCHAR(30) | NN | `DEP-…` or `PAY-…`, for searching |
| `description` | VARCHAR(200) | NN | e.g. "Payment to Atlas Logistics" |
| `created_by` | BIGINT | yes | FK → `users.id` (who caused the posting) |
| `created_at` | TIMESTAMPTZ | NN | default now() |

`uq_journal_source UNIQUE (entry_type, source_id)` means each document can be posted only once per entry type.

### 2.6 `journal_lines`: the individual debits and credits

| Column | Type | Null | Description |
|---|---|---|---|
| `id` | BIGSERIAL | NN | PK |
| `entry_id` | BIGINT | NN | FK → `journal_entries.id` |
| `account_id` | BIGINT | NN | FK → `accounts.id` |
| `direction` | VARCHAR(6) | NN | `DEBIT` or `CREDIT` |
| `amount` | NUMERIC(19,2) | NN | `CHECK (amount > 0)` |
| `balance_after` | NUMERIC(19,2) | NN | Account balance immediately after this line; `CHECK (balance_after >= 0)`. Used for running-balance statements |
| `created_at` | TIMESTAMPTZ | NN | default now() |

### 2.7 `reconciliation_runs`: one row per processed settlement file

| Column | Type | Null | Description |
|---|---|---|---|
| `id` | BIGSERIAL | NN | PK |
| `file_name` | VARCHAR(255) | NN | Sanitised original name |
| `file_hash` | VARCHAR(64) | NN | SHA-256 of the file content (hex); used to detect a duplicate upload |
| `reprocess_of` | BIGINT | yes | FK → `reconciliation_runs.id`: the earlier run of the same file |
| `uploaded_by` | BIGINT | NN | FK → `users.id` |
| `total_rows` | INTEGER | NN | Data rows in the file |
| `matched`, `already_settled`, `mismatched`, `not_found`, `duplicates`, `invalid`, `invalid_state`, `missing_in_file` | INTEGER | NN | Count of records per outcome |
| `created_at` | TIMESTAMPTZ | NN | default now() |

### 2.8 `reconciliation_records`: the result for each row, plus each missing payment

| Column | Type | Null | Description |
|---|---|---|---|
| `id` | BIGSERIAL | NN | PK |
| `run_id` | BIGINT | NN | FK → `reconciliation_runs.id` |
| `line_number` | INTEGER | yes | Line in the CSV; NULL for `MISSING_IN_FILE` records |
| `reference` | VARCHAR(64) | yes | Reference as reported, in upper case |
| `reported_amount` | NUMERIC(19,2) | yes | Amount in the bank file |
| `expected_amount` | NUMERIC(19,2) | yes | Amount of the FinLedger payment |
| `payment_id` | BIGINT | yes | FK → `payments.id` when a payment was found |
| `outcome` | VARCHAR(30) | NN | `MATCHED`, `ALREADY_SETTLED`, `AMOUNT_MISMATCH`, `NOT_FOUND`, `DUPLICATE_IN_FILE`, `INVALID_ROW`, `INVALID_STATE` or `MISSING_IN_FILE` |
| `message` | VARCHAR(200) | NN | Human-readable explanation |
| `review_status` | VARCHAR(20) | NN | `NOT_REQUIRED` (matched / already settled), `OPEN` (exception) or `RESOLVED` |
| `review_note` | VARCHAR(500) | yes | Administrator's resolution note (3–500 characters) |
| `reviewed_by` | BIGINT | yes | FK → `users.id` |
| `reviewed_at` | TIMESTAMPTZ | yes | |
| `created_at` | TIMESTAMPTZ | NN | default now() |

### 2.9 `outbox_events`: transactional outbox

| Column | Type | Null | Description |
|---|---|---|---|
| `event_id` | VARCHAR(100) | NN | PK, `<reference>:<type>`, so the same event can never be stored twice |
| `event_type` | VARCHAR(40) | NN | `DEPOSIT_RECEIVED`, `PAYMENT_CREATED`, `PAYMENT_FAILED`, `PAYMENT_CANCELLED` or `PAYMENT_SETTLED` |
| `payload` | TEXT | NN | JSON |
| `attempts` | INTEGER | NN | Delivery attempts |
| `sent` | BOOLEAN | NN | Delivered to Kafka |
| `due` | TIMESTAMPTZ | NN | Next attempt time |
| `created_at` | TIMESTAMPTZ | NN | |

Events are written **in the same transaction** as the ledger change. The optional `OutboxRelay` (enabled with `EVENTS_ENABLED=true`) publishes them to the Kafka topic `payments`, or to `payments.dlt` after 3 failed attempts. The relay is off by default and in the hosted deployment.

---

## 3. Relationships

| Parent | Child | Cardinality | Foreign key | Meaning |
|---|---|---|---|---|
| users | accounts | 1 : 0..1 | `accounts.owner_id` (unique) | A customer owns exactly one wallet; admins and system accounts have none |
| users | payments | 1 : 0..* | `payments.user_id` | A user makes payments |
| accounts | deposits | 1 : 0..* | `deposits.account_id` | A wallet receives deposits |
| users | deposits | 1 : 0..* | `deposits.created_by` | An admin records deposits |
| journal_entries | journal_lines | 1 : 2..* | `journal_lines.entry_id` | An entry has at least two lines (enforced by trigger) |
| accounts | journal_lines | 1 : 0..* | `journal_lines.account_id` | Every line affects one account |
| users | journal_entries | 0..1 : 0..* | `journal_entries.created_by` | Actor of a posting |
| users | reconciliation_runs | 1 : 0..* | `uploaded_by` | Admin uploads files |
| reconciliation_runs | reconciliation_runs | 0..1 : 0..* | `reprocess_of` | A reprocess points to the earlier run |
| reconciliation_runs | reconciliation_records | 1 : 0..* | `run_id` | Results of one run |
| payments | reconciliation_records | 0..1 : 0..* | `payment_id` | Records about a payment across runs |
| users | reconciliation_records | 0..1 : 0..* | `reviewed_by` | Reviewer of an exception |

---

## 4. Constraints, triggers and indexes

### 4.1 Integrity rules enforced by PostgreSQL itself

These hold even if the Java code had a bug, because the database refuses the change.

| Rule | Database object | Proven by test |
|---|---|---|
| Every journal entry balances, with ≥ 2 lines and Σ debit = Σ credit | `CONSTRAINT TRIGGER trg_journal_entry_balanced` (`DEFERRABLE INITIALLY DEFERRED`), function `check_journal_entry_balanced()` | `LedgerTest.databaseRejectsAnUnbalancedJournalEntry` |
| The ledger is append-only | `trg_journal_entries_immutable` and `trg_journal_lines_immutable` (BEFORE UPDATE OR DELETE), function `reject_ledger_change()` | `LedgerTest.journalIsAppendOnly` |
| No negative balance | `ck_accounts_balance_non_negative`, `ck_journal_lines_balance` | `LedgerTest.databaseRejectsNegativeBalances` |
| A payment request is stored at most once | `uq_payments_idempotency (user_id, idempotency_key)` | `PaymentTest.concurrentRetriesCreateExactlyOnePayment` |
| A document is posted at most once per type | `uq_journal_source (entry_type, source_id)` | `PaymentTest.cancelReversesThePaymentOnceOnly`, `ReconciliationTest.duplicateFileIsRefusedAndReprocessingNeverPostsTwice` |
| Only valid states and values | `CHECK` constraints on role, account type, status, direction, outcome, review status and amounts | `DatabaseSchemaTest`, validation tests |

**Why the balancing trigger is *deferred*:** the lines of one entry are inserted one at a time. After the first line the entry is temporarily unbalanced. A deferred constraint trigger runs at **COMMIT**, after all lines exist, and if the entry is unbalanced the whole transaction is rolled back.

### 4.2 Indexes

| Index | Columns | Supports |
|---|---|---|
| `ix_payments_user_created` | payments (user_id, created_at DESC) | A customer's payment list, newest first |
| `ix_payments_status` | payments (status) | Status filter; finding PROCESSING payments during reconciliation |
| `ix_payments_created` | payments (created_at) | Date-range reports |
| `ix_journal_entries_created` | journal_entries (created_at) | Journal by period |
| `ix_journal_entries_reference` | journal_entries (source_reference) | Postings shown on the payment detail page |
| `ix_journal_lines_entry` | journal_lines (entry_id) | Loading the lines of an entry; the balancing trigger |
| `ix_journal_lines_account` | journal_lines (account_id, id) | Account statements in posting order |
| `ix_reconciliation_runs_hash` | reconciliation_runs (file_hash) | Duplicate-file check |
| `ix_reconciliation_runs_created` | reconciliation_runs (created_at) | Run list, reports |
| `ix_reconciliation_records_run` | reconciliation_records (run_id, id) | Records of one run |
| `ix_reconciliation_records_review` | reconciliation_records (review_status) | "Exceptions to review" list |
| `ix_reconciliation_records_payment` | reconciliation_records (payment_id) | Reconciliation history of a payment |
| `ix_outbox_pending` | outbox_events (due) **WHERE NOT sent** | Partial index: the relay reads only pending events |

Every UNIQUE constraint also creates an index (for example `payments.reference` and `accounts.code`).

### 4.3 Normalisation

The tables are in third normal form (3NF): every non-key column depends on the key, the whole key and nothing but the key. There are two deliberate, controlled exceptions:

* `accounts.balance` can be recomputed from `journal_lines`. It is stored so the current balance can be read and locked as one row. The **integrity check** (`GET /api/admin/ledger/integrity`) recomputes every balance from the journal and reports any difference.
* `journal_lines.balance_after` is a snapshot that makes running-balance statements cheap.

---

## 5. Schema management with Flyway

1. At startup Spring Boot runs Flyway before the application accepts requests.
2. Flyway creates `flyway_schema_history` (if absent), compares it with the files in `db/migration`, and applies any not yet applied **in version order** (`V1__…`, then `V2__…`), each in a transaction.
3. It records each applied file with its checksum. If an applied file is later edited, startup fails with a checksum error, so history cannot be silently rewritten.
4. Hibernate runs with `spring.jpa.hibernate.ddl-auto=validate`: it only checks that the Java entities match the tables and never creates or alters them.
5. **A future change** goes in a new file, for example `V2__add_payee_ifsc.sql`. V1 is never edited.

On the Render deployment of 28 Dec 2026, the logs showed "Creating Schema History table" and "Migrating schema "public" to version "1 - initial schema"". `DatabaseSchemaTest.runsOnPostgresWithFlywayMigrations` checks that the history and the trigger exist.

---

## 6. Double-entry bookkeeping in FinLedger

### 6.1 Debit and credit rules

Every account has a **normal balance**:

| Account | Type | Increases with | Decreases with |
|---|---|---|---|
| `SYS-BANK` | ASSET (money the business holds) | DEBIT | CREDIT |
| `SYS-CLEARING` | LIABILITY (payments accepted, not yet paid by the bank) | CREDIT | DEBIT |
| `WALLET-n` | LIABILITY (money owed to customer n) | CREDIT | DEBIT |

This is implemented in `Account.effectOf`: a line increases the balance when the account is an ASSET and the line is a DEBIT, or when it is a LIABILITY and the line is a CREDIT. In every other case it decreases the balance.

### 6.2 What each business event posts

| Event | Service method | Entry type | Debit | Credit |
|---|---|---|---|---|
| Admin records a deposit | `DepositService.deposit` | DEPOSIT | SYS-BANK | WALLET |
| Customer makes a payment | `PaymentService.create` | PAYMENT | WALLET | SYS-CLEARING |
| Payment is cancelled | `PaymentService.cancel` | PAYMENT_REVERSAL | SYS-CLEARING | WALLET |
| Bank file confirms the payment | `PaymentService.settle` (called by reconciliation) | SETTLEMENT | SYS-CLEARING | SYS-BANK |

A payment that fails for insufficient funds is stored with status `FAILED` and **posts nothing**.

### 6.3 Worked example (observed values)

These figures come from the local Docker walkthrough of 27 Dec 2026, checked afterwards with SQL on the database:

| # | Event | Lines | SYS-BANK | SYS-CLEARING | WALLET-2 |
|---|---|---|---|---|---|
| 1 | DEP-100001, ₹50,000.00 | Dr SYS-BANK 50,000.00 · Cr WALLET-2 50,000.00 | 50,000.00 | 0.00 | 50,000.00 |
| 2 | PAY-100001, ₹2,500.00 | Dr WALLET-2 2,500.00 · Cr SYS-CLEARING 2,500.00 | 50,000.00 | 2,500.00 | 47,500.00 |
| 3 | PAY-100002, ₹780.50 | Dr WALLET-2 780.50 · Cr SYS-CLEARING 780.50 | 50,000.00 | 3,280.50 | 46,719.50 |
| 4 | Settlement of PAY-100001 | Dr SYS-CLEARING 2,500.00 · Cr SYS-BANK 2,500.00 | 47,500.00 | 780.50 | 46,719.50 |

Check afterwards:
* Σ debits = Σ credits = **₹55,780.50**.
* Accounting equation: **Assets = Liabilities**, so SYS-BANK 47,500.00 = SYS-CLEARING 780.50 + WALLET-2 46,719.50.

### 6.4 How a balance is calculated

* **Current balance** is `accounts.balance`. `LedgerService.post` updates it inside the posting transaction while the row is locked, and stores the result in the line's `balance_after`.
* **Recomputed balance** (integrity check and balance report): for an ASSET account it is Σ debit − Σ credit, and for a LIABILITY account Σ credit − Σ debit, summed over `journal_lines`.
* **Opening / closing balance for a period** (`GET /api/admin/reports/balances`): opening = the recomputed balance up to the start date, then add the period's movement. Tested by `ReportTest.balanceReportReconcilesOpeningAndClosing`.

### 6.5 How consistency is maintained

1. **One transaction per business operation.** Each of `PaymentService.create`, `cancel`, `DepositService.deposit` and `ReconciliationService.process` is `@Transactional`. The payment row, the journal entry, its lines, the balance updates and the outbox event commit together or not at all. `PaymentTest.rolledBackTransactionLeavesNoTrace` proves the rollback leaves nothing behind.
2. **Row locks in a fixed order.** `LedgerService.lock` reads the affected accounts with `SELECT … FOR UPDATE` (`PESSIMISTIC_WRITE`) **sorted by id**. A second transaction on the same accounts waits; the fixed order means two transactions can never wait for each other in a circle, so they cannot deadlock. `PaymentTest.concurrentPaymentsCannotOverdraw` runs 8 parallel ₹60 lakh payments against ₹1 crore: exactly one succeeds.
3. **Validation before writing.** `LedgerService.validateBalanced` rejects legs that do not sum to zero or have non-positive amounts. `Account.apply` refuses a negative result with `INSUFFICIENT_FUNDS` (HTTP 422).
4. **The database as the last line of defence:** the deferred balancing trigger, append-only triggers and CHECK constraints in §4.1.
5. **Corrections by reversal.** A cancelled payment is never edited or deleted in the ledger; a new `PAYMENT_REVERSAL` entry returns the money.

### 6.6 How duplicate payments are prevented

| Layer | Mechanism |
|---|---|
| Browser | The Angular "New payment" panel creates one random `Idempotency-Key` (UUID) when it opens and reuses it on retry |
| API | The `Idempotency-Key` header is required and must match `[A-Za-z0-9-]{8,64}` |
| Service | After locking the wallet, `PaymentService.create` looks up `(user_id, idempotency_key)`. Same details: the stored payment is returned (`Idempotent-Replayed: true`). Different details: `409 IDEMPOTENCY_CONFLICT` |
| Database | `uq_payments_idempotency` rejects a second row even if two requests raced; `uq_journal_source` rejects a second PAYMENT posting for the same payment |
| Reconciliation | A file with the same SHA-256 is refused (`409 DUPLICATE_FILE`) unless reprocessing is requested. On reprocessing, already-settled payments become `ALREADY_SETTLED` and nothing is posted |

`PaymentTest.concurrentRetriesCreateExactlyOnePayment` sends **40 parallel requests with one key** and asserts exactly 1 payment, 2 journal lines and 1 outbox event.

---

## 7. Transactions: summary for the viva

* **Atomicity**: everything in one operation commits or rolls back together (`@Transactional`).
* **Consistency**: constraints and the deferred trigger make an unbalanced ledger impossible to commit.
* **Isolation**: PostgreSQL's default READ COMMITTED, plus explicit `SELECT … FOR UPDATE` row locks on the accounts and payments being changed.
* **Durability**: after COMMIT, PostgreSQL's write-ahead log keeps the change even if the server crashes.
