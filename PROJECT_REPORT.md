# FinLedger — Financial Ledger and Payment Reconciliation System

### Project Report

*Individual project · Java (Spring Boot) · PostgreSQL · Angular (HTML, CSS, JavaScript/TypeScript)*

---

## Table of contents

1. Introduction
2. Existing system
3. Proposed system
4. Requirements analysis
5. System design
6. Data flow diagrams and UML
7. ER diagram and database design
8. Implementation
9. Testing
10. Screenshots
11. Conclusion
12. Future scope
13. Bibliography

---

## 1. Introduction

### 1.1 Background

A payment is not finished when a customer presses *Pay*. The money first leaves the customer's balance. It then sits "in transit" until the bank actually pays the beneficiary, and only the bank's **settlement report** confirms that this happened. Between those steps there are many chances for error. A request can be retried and paid twice. Two requests can spend the same balance. The bank can settle a different amount, or report a payment the business never made.

Accountants have solved the record-keeping half of this problem for centuries with **double-entry bookkeeping**. Every transaction is written as debits and credits of equal value to at least two accounts, so the total of all debits always equals the total of all credits. Operations teams solve the verification half with **reconciliation**. They compare their own records with the bank's and investigate every difference.

### 1.2 Purpose of the project

FinLedger implements both halves in one web application:

* a **ledger** in which every rupee is accounted for, and which the database itself refuses to leave unbalanced; and
* a **reconciliation** module that reads the bank's settlement CSV, settles the payments it confirms and lists every exception for a person to review.

### 1.3 Organisation of the report

Sections 2–4 describe the problem and the requirements. Sections 5–7 present the design: architecture, data flow, UML and database. Section 8 explains the implementation of the important parts. Section 9 describes the testing approach and the tests that exist. Sections 10–13 cover screenshots, conclusions and future work.

---

## 2. Existing system

### 2.1 Typical manual practice

In many small organisations, payments are recorded in a spreadsheet with one row per payment and a running "balance" column. Each morning a staff member downloads the bank's settlement report and ticks off matching rows by eye.

### 2.2 Limitations

| Problem | Consequence |
|---|---|
| Single-entry records (a balance column) | Nothing proves the balance is right; one typing error silently changes it |
| Records can be edited or deleted | No audit trail; past states cannot be reconstructed |
| No concurrency control | Two people (or two requests) can spend the same balance |
| No duplicate detection | A retried or double-clicked payment is paid twice |
| Manual matching | Slow; amount differences, unknown references and missing settlements are overlooked |
| No access control | Anyone with the file can see and change everything |

### 2.3 Starting point of this project

FinLedger began as a compact demonstration with a single Java package, an H2 in-memory database by default and anonymous browser "workspaces". It had a few strong ideas that were kept:

* pessimistic locking in a fixed order;
* idempotent replay of a payment command;
* paired postings that sum to zero;
* a transactional outbox;
* a polished Angular interface.

It had no users, roles, migrations, deposits, stored reconciliation results or reports, and it shipped fixture data. [PROJECT_GAP_ANALYSIS.md](PROJECT_GAP_ANALYSIS.md) lists every gap that was found and how it was closed.

---

## 3. Proposed system

### 3.1 Overview

FinLedger is a three-tier web application.

* **Customers** register, receive a rupee wallet, make payments to external payees, follow each payment until it is settled and download their statement.
* **Administrators** manage users, record deposits, monitor all payments and the general ledger, upload bank settlement files, review reconciliation exceptions and run reports.

### 3.2 Advantages over the existing system

| Existing problem | FinLedger solution |
|---|---|
| Unprovable balances | Double-entry journal; balances re-computed from the journal by an integrity check |
| Edits and deletions | Journal is append-only (PostgreSQL triggers); corrections are reversal entries |
| Concurrent spending | Row locks (`SELECT … FOR UPDATE`) in a fixed order; `CHECK (balance >= 0)` |
| Duplicate payments | `Idempotency-Key` per request, unique per user; one posting per (type, document) |
| Manual matching | Automatic reconciliation with eight outcome categories and a review workflow |
| No access control | Login, BCrypt passwords, roles, ownership checks, CSRF protection, lockout |

### 3.3 Feasibility

* **Technical.** The application uses only mature, widely documented open-source technology: Java, Spring Boot, PostgreSQL and Angular.
* **Economic.** All tools are free. It runs on a student laptop with Docker, or on free hosting tiers such as Render and Vercel.
* **Operational.** The interface follows familiar web patterns, and validation messages explain how to correct input.

---

## 4. Requirements analysis

### 4.1 Actors

* **Visitor**: can register or sign in.
* **Customer (USER)**: manages their own wallet and payments.
* **Administrator (ADMIN)**: runs operations.

### 4.2 Functional requirements

| ID | Requirement | Actor |
|---|---|---|
| FR1 | Register with name, email and password; sign in; sign out | Visitor/All |
| FR2 | Lock an account for 15 minutes after five failed sign-ins | System |
| FR3 | View and edit own profile; change password | All |
| FR4 | View wallet balance and statement with running balance, filtered by date | Customer |
| FR5 | Create a payment (payee name, account, amount, description); never twice for one request | Customer |
| FR6 | Reject payments exceeding the balance (stored as FAILED, nothing debited) | System |
| FR7 | Search, filter (status, date, amount), sort and page payments; view details with postings | Customer/Admin |
| FR8 | Cancel a payment that is still awaiting settlement | Customer/Admin |
| FR9 | List, search and filter users; enable/disable; change role; unlock | Admin |
| FR10 | Record a deposit to a customer wallet | Admin |
| FR11 | Upload a settlement CSV; validate format and content | Admin |
| FR12 | Classify each row and each unsettled payment; settle matched payments | System |
| FR13 | Refuse an already processed file unless reprocessing is requested; never post twice | System |
| FR14 | Review and resolve reconciliation exceptions with a note | Admin |
| FR15 | Dashboards, payment/balance/reconciliation reports by date range, CSV export | Customer/Admin |
| FR16 | Ledger integrity check | Admin |

### 4.3 Non-functional requirements

| Category | Requirement |
|---|---|
| Correctness | No operation may leave the ledger unbalanced; database constraints back up application rules |
| Security | Hashed passwords; no secrets in code; generic error messages; CSRF protection; least privilege |
| Reliability | Each business operation is one ACID transaction; failures roll back completely |
| Usability | Responsive layout; loading, empty, success and error states; field-level validation |
| Maintainability | Modular packages; one class changes balances; versioned migrations; automated tests |
| Portability | Configuration through environment variables; Docker Compose for local setup |

### 4.4 Hardware and software requirements

See [SYNOPSIS.md §7](SYNOPSIS.md#7-hardware-and-software-requirements).

---

## 5. System design

### 5.1 Architecture

```
┌──────────────────────────── Browser ─────────────────────────────┐
│ Angular SPA: pages/ (HTML + TS), core/ (Api, Auth, guards), CSS   │
└───────────────┬──────────────────────────────────────────────────┘
                │ JSON over HTTP · JSESSIONID (HttpOnly) · X-XSRF-TOKEN
┌───────────────▼──────────────── Spring Boot ─────────────────────┐
│ Security filter chain: CSRF → session → SessionUserFilter → URL   │
│ rules (/api/admin/** = ADMIN, /api/** = signed in)                │
│                                                                    │
│ Controllers → Services (transactional) → Repositories (JPA)        │
│   user · ledger · payment · reconciliation · report · event        │
│ GlobalExceptionHandler → uniform error JSON                        │
└───────────────┬──────────────────────────────────────────────────┘
                │ JDBC (HikariCP)
┌───────────────▼──────────────── PostgreSQL 16 ───────────────────┐
│ Flyway migrations · constraints · indexes · triggers              │
└───────────────────────────────────────────────────────────────────┘
```

### 5.2 Module design

| Package | Responsibility | Main classes |
|---|---|---|
| `security` | filter chain, CSRF for SPA, session principal | `SecurityConfig`, `SessionUserFilter`, `AppPrincipal` |
| `user` | registration, login, profile, user admin, bootstrap admin | `AuthService`, `UserService`, `AdminBootstrap` |
| `ledger` | accounts, journal posting, statements, deposits, integrity | `LedgerService`, `LedgerQueryService`, `DepositService` |
| `payment` | payment lifecycle and search | `PaymentService` |
| `reconciliation` | CSV parsing, matching, review | `SettlementCsvParser`, `ReconciliationService` |
| `report` | dashboards, reports, CSV | `ReportService`, `ReportController` |
| `event` | transactional outbox, optional Kafka relay | `EventRecorder`, `OutboxRelay` |
| `common` | error model, paging, money rules, CSV writer | `ApiException`, `GlobalExceptionHandler`, `Money`, `Csv` |

### 5.3 Accounting model

| Account | Type | Normal balance | Meaning |
|---|---|---|---|
| `SYS-BANK` | Asset | Debit | Money held in the bank |
| `SYS-CLEARING` | Liability | Credit | Payments accepted but not yet paid out by the bank |
| `WALLET-n` | Liability | Credit | Money owed to customer *n* |

| Event | Debit | Credit | Effect |
|---|---|---|---|
| Deposit | SYS-BANK | WALLET | bank ↑, wallet ↑ |
| Payment | WALLET | SYS-CLEARING | wallet ↓, in transit ↑ |
| Cancellation | SYS-CLEARING | WALLET | in transit ↓, wallet ↑ |
| Settlement | SYS-CLEARING | SYS-BANK | in transit ↓, bank ↓ |

The accounting equation therefore always holds: **Bank = Σ Wallets + Clearing**. The admin dashboard displays it, and the integrity check verifies it.

### 5.4 Payment state machine

```
             create (enough funds)                 settlement row matches
   ┌──────────────────────────────► PROCESSING ───────────────────────────► SETTLED
   │                                    │
 request                                │ cancel (owner or admin)
   │                                    ▼
   └──── create (insufficient funds) ► FAILED          CANCELLED
```

---

## 6. Data flow diagrams and UML

### 6.1 Context diagram (DFD level 0)

```
            registration, payments,                    deposits, settlement files,
            profile, reports                           reviews, user changes
 [Customer] ───────────────────────►  (  FinLedger  )  ◄─────────────────────── [Administrator]
            ◄───────────────────────                   ───────────────────────►
            balance, statements,                       dashboards, exceptions,
            payment status, CSV                        reports, CSV
                                            │
                                            ▼ settlement file (CSV, produced by)
                                         [Bank]
```

### 6.2 DFD level 1

| Process | Input | Output | Data stores |
|---|---|---|---|
| 1.0 Authenticate | credentials, registration data | session, user profile | D1 Users, D2 Accounts |
| 2.0 Post to ledger | balanced legs from 3.0, 4.0 and 5.0 | updated balances, journal lines | D2 Accounts, D3 Journal |
| 3.0 Manage payments | payment request + idempotency key | payment record, status | D4 Payments, D3 Journal |
| 4.0 Record deposits | user, amount | deposit, wallet credit | D5 Deposits, D3 Journal |
| 5.0 Reconcile | settlement CSV | run, records, settlements | D4 Payments, D6 Runs/Records, D3 Journal |
| 6.0 Review exceptions | resolution note | resolved record | D6 |
| 7.0 Report | date range | dashboards, reports, CSV | D2–D6 |

### 6.3 Use-case diagram (description)

* **Customer**: Register · Sign in · Sign out · Edit profile · Change password · View dashboard · View statement · Create payment · Cancel payment · Search payments · View payment detail · View reports · Export CSV.
* **Administrator**: Sign in · Manage users (enable/disable, role, unlock) · Record deposit · Monitor payments · Cancel payment · View general ledger · Check integrity · Upload settlement file · Reprocess file · Resolve exception · View reports · Export CSV.
* **«include»**: *Create payment*, *Record deposit*, *Cancel payment* and *Upload settlement file* all include **Post journal entry**.

### 6.4 Class diagram (main classes)

```
User 1 ─── 0..1 Account (wallet) 1 ─── * JournalLine * ─── 1 JournalEntry
  │                                                          (entryType, sourceId, sourceReference)
  └── 1 ─── * Payment                       ReconciliationRun 1 ─── * ReconciliationRecord ─── 0..1 Payment

LedgerService      + lock(accountIds) + post(type, sourceId, ref, description, actor, legs)
PaymentService     + create(user, key, request) + cancel(user, id) + settle(payment, amount, at, actor) + search(filter)
ReconciliationService + process(admin, fileName, bytes, reprocess) + resolve(admin, recordId, note)
SettlementCsvParser   + parse(bytes) : List<Row>
```

### 6.5 Sequence diagram: create payment

```
Browser          PaymentController   PaymentService        LedgerService            PostgreSQL
   │ POST /api/payments (Idempotency-Key)│                    │                         │
   │───────────────►│──create()─────────►│ BEGIN              │                         │
   │                │                    │──lock(wallet,clearing)──────────────────────►│ SELECT … FOR UPDATE (ascending id)
   │                │                    │──find payment by (user,key)─────────────────►│
   │                │                    │  found? → same details → return (200, replay) │
   │                │                    │          different   → 409                   │
   │                │                    │  balance < amount → save FAILED (422)        │
   │                │                    │──save PROCESSING───────────────────────────►│ INSERT payments
   │                │                    │──post(PAYMENT, Dr wallet, Cr clearing)──────►│ INSERT entry + 2 lines, UPDATE balances
   │                │                    │──record outbox event───────────────────────►│ INSERT outbox_events
   │                │                    │ COMMIT ─────────────────────────────────────►│ deferred trigger: debits = credits ✓
   │◄──── 201 Created ──────────────────────│                                         │
```

### 6.6 Sequence diagram: reconcile settlement file

```
Admin → POST /api/admin/reconciliation/runs (file, reprocess)
  ReconciliationService.process  [one transaction]
    1. SHA-256(file); same hash exists and not reprocess → 409 DUPLICATE_FILE
    2. SettlementCsvParser.parse → header/encoding/size errors → 400; row errors → INVALID_ROW
    3. lock SYS-CLEARING, SYS-BANK
    4. for each row: duplicate? → DUPLICATE_IN_FILE
                     lock payment by reference (FOR UPDATE)
                     none → NOT_FOUND
                     PROCESSING & amount equal → PaymentService.settle (Dr clearing, Cr bank) → MATCHED
                     PROCESSING & amount differs → AMOUNT_MISMATCH (open)
                     SETTLED & same amount → ALREADY_SETTLED (nothing posted)
                     CANCELLED/FAILED/settled at other amount → INVALID_STATE (open)
    5. PROCESSING payments not in the file → MISSING_IN_FILE (open)
    6. save run counters and records → COMMIT
```

### 6.7 Activity diagram: exception review

```
Open exceptions list → select record → read message, reported vs expected amount, linked payment
  → investigate externally (bank, customer) → enter resolution note (3–500 chars) → Mark as resolved
  → record becomes RESOLVED (reviewer and time stored) → disappears from the open list
```

---

## 7. ER diagram and database design

### 7.1 Entity-relationship description

```
USERS (id PK, email UQ, full_name, password_hash, role, enabled, failed_login_attempts, locked_until, created_at, updated_at, version)
   │1
   │0..1
ACCOUNTS (id PK, code UQ, name, type, owner_id FK→USERS UQ, balance ≥ 0, currency, created_at, version)
   │1
   │*
JOURNAL_LINES (id PK, entry_id FK→JOURNAL_ENTRIES, account_id FK→ACCOUNTS, direction, amount > 0, balance_after ≥ 0, created_at)
   │*
   │1
JOURNAL_ENTRIES (id PK, entry_type, source_id, source_reference, description, created_by FK→USERS, created_at; UQ(entry_type, source_id))

USERS 1 ── * PAYMENTS (id PK, reference UQ, user_id FK, idempotency_key, payee_name, payee_account, amount > 0, currency, description,
                       status, failure_reason, settled_amount, settled_at, created_at, updated_at, version; UQ(user_id, idempotency_key))
ACCOUNTS 1 ── * DEPOSITS (id PK, reference UQ, account_id FK, amount > 0, note, idempotency_key, created_by FK→USERS, created_at;
                          UQ(created_by, idempotency_key))
USERS 1 ── * RECONCILIATION_RUNS (id PK, file_name, file_hash, reprocess_of FK→RUNS, uploaded_by FK, counters…, created_at)
RECONCILIATION_RUNS 1 ── * RECONCILIATION_RECORDS (id PK, run_id FK, line_number, reference, reported_amount, expected_amount,
                          payment_id FK→PAYMENTS, outcome, message, review_status, review_note, reviewed_by FK→USERS, reviewed_at, created_at)
OUTBOX_EVENTS (event_id PK, event_type, payload, attempts, sent, due, created_at)
```

A journal entry's `source_id` points to a `deposits` row for `DEPOSIT` entries and to a `payments` row for the other types.

### 7.2 Integrity rules enforced by PostgreSQL

| Rule | Mechanism |
|---|---|
| Every entry balances (≥ 2 lines, Σ debit = Σ credit) | `CONSTRAINT TRIGGER trg_journal_entry_balanced … DEFERRABLE INITIALLY DEFERRED` |
| Journal cannot be changed | `BEFORE UPDATE OR DELETE` triggers raising an exception |
| No negative balance | `CHECK (balance >= 0)` on accounts and on `balance_after` |
| One posting per document and type | `UNIQUE (entry_type, source_id)` |
| No duplicate payment per request | `UNIQUE (user_id, idempotency_key)` |
| A settled payment has a settlement amount and time | `CHECK (status <> 'SETTLED' OR (settled_amount IS NOT NULL AND settled_at IS NOT NULL))` |
| Valid enumerations | `CHECK (… IN (…))` on role, type, status, direction, outcome, review_status |

### 7.3 Normalisation

* The tables are in **third normal form**. Non-key attributes depend only on the key, and nothing is repeated.
* `accounts.balance` is a deliberate, controlled denormalisation. It can always be recomputed from `journal_lines`. It is kept for fast reads and to provide a single row to lock. The integrity check proves it equals the journal.
* `journal_lines.balance_after` is a snapshot that makes statements cheap to produce.

### 7.4 Indexes

* Payments: `(user_id, created_at DESC)`, `status`, `created_at`.
* Journal: `journal_lines (account_id, id)`, `(entry_id)`, `journal_entries (created_at)`, `(source_reference)`.
* Reconciliation: `runs (file_hash)`, `runs (created_at)`, `records (run_id, id)`, `records (review_status)`, `records (payment_id)`.
* Outbox: a partial index `(due) WHERE NOT sent`.

### 7.5 Migrations

The schema is in `src/main/resources/db/migration/V1__initial_schema.sql`. Flyway applies it at startup and records it in `flyway_schema_history`. Hibernate runs with `ddl-auto=validate`: it checks that the entities match the tables but never changes them.

---

## 8. Implementation

### 8.1 Technology stack

Java 21 · Spring Boot 3.5 · Spring Security 6.5 · Hibernate 6.6 · Flyway 11 · PostgreSQL 16 · Angular 20 · TypeScript 5.9 · JUnit 5 · Testcontainers 1.21 · Docker Compose.

### 8.2 Posting a journal entry (`LedgerService.post`)

1. Check that there are at least two legs, every amount is positive and Σ debits = Σ credits.
2. Lock all affected accounts with `SELECT … FOR UPDATE` **in ascending id order**. Every transaction acquires locks in the same order, so two transactions can never wait for each other in a cycle (no deadlock).
3. Refuse the posting if an entry of the same type already exists for the same document.
4. Apply each leg. An asset grows with a debit and a liability grows with a credit. If any balance would become negative, throw `INSUFFICIENT_FUNDS`, and the whole transaction rolls back.
5. Insert the entry and its lines, each with `balance_after`.
6. At COMMIT, PostgreSQL's deferred trigger re-checks that the entry balances.

### 8.3 Idempotent payment creation (`PaymentService.create`)

The browser generates a UUID `Idempotency-Key` when the *New payment* panel opens, and reuses it if the request has to be retried. The server:

1. locks the wallet and clearing accounts;
2. looks up an existing payment for `(user, key)`:
   * if it exists with the same details, it is returned (`200`, header `Idempotent-Replayed: true`);
   * if it exists with different details, the server answers `409`;
3. otherwise checks the balance:
   * if the balance is too low, it stores a `FAILED` payment and answers `422`;
   * otherwise it saves a `PROCESSING` payment and posts *Dr wallet / Cr clearing*.

A concurrent duplicate waits at step 1 and then finds the committed payment at step 2. The unique constraint `(user_id, idempotency_key)` is the final safeguard.

### 8.4 Reconciliation (`ReconciliationService.process`)

* **Validation** (`SettlementCsvParser`):
  * The file must be strict UTF-8: invalid byte sequences are rejected.
  * A leading byte-order mark (BOM) is removed.
  * The header must be `reference,amount[,settlement_date]` (case-insensitive).
  * At most 10,000 rows and 1 MB.
  * References must match `[A-Z0-9-]{1,30}`.
  * Amounts must be positive with at most two decimals and at most ₹1,00,00,000.
  * Dates must be ISO `YYYY-MM-DD` and not in the future.

  File-level problems reject the upload with `400`. Row-level problems are kept as `INVALID_ROW` records, so valid rows are still processed and the bad ones can be reviewed.
* **Atomicity**: the file is processed in a single transaction.
* **Duplicate files** are detected by the SHA-256 hash of the content.
* **Reprocessing**: settled payments are reported as `ALREADY_SETTLED`. The status check and the unique posting key make a second settlement impossible.

### 8.5 Security implementation

* `BCryptPasswordEncoder` hashes passwords. Login spends the same BCrypt time when the email is unknown, so response time does not reveal which emails exist. The error message is identical in both cases.
* Login rotates the session id (`changeSessionId`) to prevent session fixation. Logout invalidates the session and deletes the cookie.
* CSRF: `CookieCsrfTokenRepository` writes the readable `XSRF-TOKEN` cookie, and Angular's `HttpClient` echoes it in `X-XSRF-TOKEN`.
* `SessionUserFilter` reloads the user on each API request, so a disabled user is signed out at once and a role change takes effect immediately.
* Authorisation:
  * URL rules: `/api/admin/**` requires ADMIN.
  * Ownership checks in services: a customer requesting another customer's payment receives `404`, so the payment's existence is not revealed.
* Errors: `GlobalExceptionHandler` returns `{status, code, message, fields}` without stack traces. `server.error.include-*` is set to `never`.
* Logs contain user ids and references, never passwords or tokens.
* CSV exports quote every cell and prefix formula-like values with `'` (OWASP CSV-injection guidance).
* Security headers: Content-Security-Policy (`default-src 'self'`, `frame-ancestors 'none'`), `X-Content-Type-Options` and Referrer-Policy.
* Secrets come only from environment variables. The first administrator is created from `FINLEDGER_ADMIN_*` variables.

### 8.6 Frontend implementation

* **Structure**:
  * `core/api.ts`: one typed method per endpoint.
  * `core/auth.ts`: signal-based session state, the `authGuard`, `adminGuard` and `guestGuard` route guards, and an interceptor that returns to the login page on `401`.
  * `pages/*`: one component per screen, each with a separate HTML template.
* **Styling**: the original FinLedger design (tokens, cards, tables, drawer and status pills) is kept in `styles.css` and extended for forms, panels and admin views. Media queries at 1080, 900 and 650 px make the layout responsive.
* **States**: every page shows a loading message, an empty-table message, success notices and error notices with *Retry*.
* **Validation**: forms validate in the browser (required fields, email, password rule, amount range and decimals). The server's per-field messages are displayed next to the inputs.

### 8.7 Configuration and deployment

* `application.properties` reads every value from environment variables.
* `docker-compose.yml` starts PostgreSQL 16 and the application.
* `Dockerfile` builds Angular, then the jar, and runs as a non-root user.
* `render.yaml` provisions a Render PostgreSQL database and wires it to the service.

---

## 9. Testing

### 9.1 Strategy

* **Unit tests** (no database): CSV parsing rules and CSV export escaping.
* **Integration tests** (the main suite):
  * Each run starts a real **PostgreSQL 16** container (Testcontainers) and applies the production Flyway migration.
  * HTTP behaviour is tested with MockMvc, including security filters, CSRF and JSON.
  * One test (`BrowserSessionFlowTest`) runs an embedded server and drives it over real HTTP with cookies, exactly as the browser does.
* **Concurrency tests** run many parallel requests against the real database to prove the locking strategy.
* **Optional relay test** (`OutboxRelayIT`, `mvn verify`) also starts Kafka and Redis.

### 9.2 Test cases

| # | Test | Expected result |
|---|---|---|
| 1 | Register; inspect stored password | 201; stored value is a BCrypt hash, not the password; wallet created with ₹0 |
| 2 | Register twice with the same email / weak password | 409 `EMAIL_TAKEN` / 400 with field message |
| 3 | Login, call protected endpoint, logout, call again | 200, 200, 204, 401 |
| 4 | Five wrong passwords, then the correct one | 401 ×5, then 401 `ACCOUNT_LOCKED` |
| 5 | POST without CSRF token | 403 |
| 6 | Real HTTP: get CSRF cookie, register with/without header, session cookie flags | 403 without header; 201 with header; `JSESSIONID` is HttpOnly |
| 7 | Customer calls admin endpoints; anonymous calls user endpoints | 403; 401 |
| 8 | Customer opens/cancels another customer's payment | 404 |
| 9 | Admin disables a user / promotes a user | the user's next request is 401 / gains admin access |
| 10 | Admin disables or demotes themselves | 409 `SELF_LOCKOUT` |
| 11 | Deposit | lines Dr SYS-BANK, Cr WALLET; balance updated; replay with same key does not double |
| 12 | Payment | lines Dr WALLET, Cr SYS-CLEARING; equal amounts |
| 13 | Insert an unbalanced entry directly with SQL | commit fails: "is unbalanced"; nothing saved |
| 14 | UPDATE/DELETE journal rows with SQL | rejected: "append-only" |
| 15 | Set an account balance negative with SQL | rejected by check constraint |
| 16 | Same idempotency key twice / with a different amount | same payment, 2 postings only / 409 |
| 17 | 40 parallel requests with one key | exactly 1 payment, 2 postings, 1 outbox event |
| 18 | 8 parallel ₹60 lakh payments on a ₹1 crore balance | exactly 1 succeeds; balance ₹40 lakh |
| 19 | Payment inside a transaction marked rollback-only | no payment, no posting, balance unchanged |
| 20 | Payment above balance | `FAILED`, no posting, HTTP 422 |
| 21 | Cancel, then cancel again | funds returned, 4 postings; second attempt 409, still 4 |
| 22 | Settlement file with matched, mismatched, unknown, duplicate, invalid and cancelled rows | each outcome counted; only the matched payment settled; bank reduced by the matched amount; unsent payment reported missing |
| 23 | Upload the same file again; then with reprocess | 409 `DUPLICATE_FILE` with run id; reprocess gives `ALREADY_SETTLED` and still exactly one settlement entry |
| 24 | Mismatch file, then corrected file | first `AMOUNT_MISMATCH`, then `MATCHED` and settled once |
| 25 | Wrong header / non-CSV upload | 400; no run saved |
| 26 | Resolve an exception without/with note, then again | 400 / resolved / 409 |
| 27 | Integrity after reconciliation | consistent; settlement lines Dr clearing, Cr bank |
| 28 | Dashboard, date-filtered report, CSV exports | correct figures; other users' data excluded |
| 29 | Balance report for today / up to yesterday | opening 0, credits 800, debits 300, closing 500 / closing 0 |
| 30 | Schema check | PostgreSQL 16, Flyway history present, system accounts and trigger exist |
| 31 | Outbox relay with Kafka and Redis | both events published, including the dead-letter case |

### 9.3 Results

The suite was executed during development with `mvn test` (51 tests) and `mvn verify` (adds `OutboxRelayIT`), using Docker and a PostgreSQL 16 container. The final run is recorded in the completion section of [PROJECT_GAP_ANALYSIS.md](PROJECT_GAP_ANALYSIS.md). Re-run the commands in [README §7](README.md#7-tests) to reproduce it. No performance benchmarks were measured for this version, so none are claimed.

---

## 10. Screenshots

> Take these from your own running instance (`docker compose up --build`, then http://localhost:8081) and insert them here. Nothing below is a placeholder image of a feature that does not exist; each item names a real screen.

| # | Screen | How to reach it |
|---|---|---|
| 10.1 | Sign-in page | `/login` |
| 10.2 | Registration with validation messages | `/register`, submit an invalid password |
| 10.3 | Customer dashboard | sign in as a customer |
| 10.4 | New payment panel | Payments → New payment |
| 10.5 | Payment list with filters | Payments, choose a status and a date |
| 10.6 | Payment detail showing debit/credit lines | click a payment |
| 10.7 | Wallet statement with running balance | Ledger |
| 10.8 | Admin overview with integrity status | sign in as admin |
| 10.9 | User management and deposit panel | Users → Deposit |
| 10.10 | General ledger and journal | Ledger (admin) |
| 10.11 | Settlement upload and duplicate-file warning | Reconciliation, upload the same file twice |
| 10.12 | Run result with outcome counters | open a run |
| 10.13 | Resolving an exception | Resolve |
| 10.14 | Reports with date range | Reports |
| 10.15 | Mobile layout | browser at 375 px width |

---

## 11. Conclusion

FinLedger meets the objectives set out in the synopsis.

* It records money with genuine double-entry bookkeeping. The ledger is protected twice: by the application and by PostgreSQL triggers and constraints.
* Payments are idempotent and safe under concurrency.
* Settlement files are reconciled automatically. Mismatches, unknown references, duplicates and missing settlements are identified, and reprocessing is safe and never duplicates a ledger entry.
* Role-based security, a responsive interface, reports and CSV exports make it usable by customers and an operations team.

The most important lesson of the project is that **financial correctness must not depend on the application alone**. Locks, unique keys, check constraints and a deferred balancing trigger in the database guarantee consistency even if a bug, a retry or a concurrent request slips past the Java code. The tests demonstrate this by attacking the database directly.

---

## 12. Future scope

* Integrate with a real payment gateway or bank API (webhooks instead of manual CSV upload).
* Multi-currency wallets with exchange-rate accounts.
* Email verification, password reset and two-factor authentication.
* Scheduled, asynchronous reconciliation for very large files, with progress reporting.
* Maker–checker approval for deposits and large payments.
* Persistent sessions (Spring Session JDBC) and horizontal scaling.
* Charts on the dashboard and PDF statements.
* Audit log viewer for administrative actions.

---

## 13. Bibliography

1. Pacioli, L. (1494). *Summa de arithmetica, geometria, proportioni et proportionalità*. Venice.
2. Kleppmann, M. (2017). *Designing Data-Intensive Applications*. O'Reilly Media.
3. Fowler, M. (2002). *Patterns of Enterprise Application Architecture*. Addison-Wesley.
4. Walls, C. (2022). *Spring in Action* (6th ed.). Manning.
5. Silberschatz, A., Korth, H. F., & Sudarshan, S. (2019). *Database System Concepts* (7th ed.). McGraw-Hill.
6. Spring Boot Reference Documentation. https://docs.spring.io/spring-boot/
7. Spring Security Reference. https://docs.spring.io/spring-security/reference/
8. PostgreSQL 16 Documentation. https://www.postgresql.org/docs/16/
9. Flyway Documentation. https://documentation.red-gate.com/flyway
10. Angular Documentation. https://angular.dev/
11. OWASP Cheat Sheet Series. https://cheatsheetseries.owasp.org/
12. Testcontainers for Java. https://java.testcontainers.org/
13. IETF HTTPAPI WG. *The Idempotency-Key HTTP Header Field* (Internet-Draft).
