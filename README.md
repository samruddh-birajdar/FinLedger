# FinLedger — Financial Ledger and Payment Reconciliation System

FinLedger is a web application for a small payments operation. Customers hold an Indian-rupee wallet and send payments to external payees. Every movement of money is recorded as a **double-entry** journal entry. Administrators credit deposits and upload the bank's **settlement file**, which FinLedger **reconciles** against its own payment records. It shows what matched, what differs and what is missing.

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.5 (Web, Security, Data JPA, Validation) |
| Database | **PostgreSQL 16** (compulsory), schema managed by **Flyway** |
| Frontend | Angular 20: HTML templates, CSS and TypeScript compiled to JavaScript |
| Tests | JUnit 5, Spring Boot Test, MockMvc, **Testcontainers (real PostgreSQL)** |
| Optional | Transactional outbox relayed to Kafka with a Redis lease (`EVENTS_ENABLED=true`) |

Documentation for the university submission:

* [SYNOPSIS.md](SYNOPSIS.md): project synopsis.
* [PROJECT_REPORT.md](PROJECT_REPORT.md): full project report.
* [PROJECT_GAP_ANALYSIS.md](PROJECT_GAP_ANALYSIS.md): the initial gap analysis and its completion status.

---

## 1. Features

**Authentication and users**
* Registration, login and logout. Passwords are hashed with BCrypt.
* Server-side sessions use an HttpOnly cookie, a 30-minute idle timeout and a new session id at login.
* CSRF protection uses the `XSRF-TOKEN` cookie and the `X-XSRF-TOKEN` header, which Angular sends automatically.
* Roles are **USER** (customer) and **ADMIN** (operations). Both the API and the Angular route guards enforce them.
* Five wrong passwords lock the account for 15 minutes.
* Disabling a user or changing their role takes effect on their next request.
* Users manage their own profile: name and password.

**Double-entry ledger**
* Chart of accounts:
  * `SYS-BANK` (asset): the settlement bank account.
  * `SYS-CLEARING` (liability): funds in transit.
  * One `WALLET-n` (liability) per customer.
* Postings by event:

  | Event | Debit | Credit |
  |---|---|---|
  | Deposit | SYS-BANK | WALLET |
  | Payment | WALLET | SYS-CLEARING |
  | Cancellation | SYS-CLEARING | WALLET |
  | Settlement | SYS-CLEARING | SYS-BANK |

* Debits always equal credits, and PostgreSQL enforces this too: a deferred constraint trigger checks it at commit.
* The journal is append-only (database triggers), and balances can never go negative (check constraint).
* Every journal line stores the running balance. An integrity check recomputes every balance from the journal.

**Payments**
* Creating a payment debits the wallet at once. The payment is `PROCESSING` until the bank settles it.
* Idempotency:
  * Every create request carries an `Idempotency-Key`.
  * A retry returns the original payment, with no second debit.
  * Reusing a key with different details returns `409`.
* Insufficient funds stores a `FAILED` payment with no ledger entry and returns `422`.
* A `PROCESSING` payment can be cancelled. A reversal entry returns the funds.
* Search by reference, payee or account; filter by status, date range and amount; sort and page.

**Reconciliation**
* Upload a settlement CSV (`reference,amount[,settlement_date]`, UTF-8, up to 1 MB and 10,000 rows).
* Each row gets one of these outcomes:

  | Outcome | Meaning |
  |---|---|
  | `MATCHED` | Settled now; a SETTLEMENT entry is posted |
  | `ALREADY_SETTLED` | Settled earlier; nothing is posted |
  | `AMOUNT_MISMATCH` | The bank reported a different amount |
  | `NOT_FOUND` | The bank reported an unknown reference |
  | `DUPLICATE_IN_FILE` | The reference appears more than once in the file |
  | `INVALID_ROW` | The row could not be parsed |
  | `INVALID_STATE` | The payment is cancelled or failed but appears in the file |
  | `MISSING_IN_FILE` | A payment awaiting settlement was not in the file |

* The whole file is processed in one transaction, so a run is saved completely or not at all.
* Safe reprocessing:
  * The same file is refused unless *reprocess* is chosen.
  * Reprocessing never posts a settlement twice: a status check plus a unique `(entry_type, source_id)` key.
* Exceptions are reviewed and resolved with an audit note.

**Administration and reports**
* Admin overview:
  * Users and payments today.
  * Bank, clearing and wallet totals.
  * Open exceptions, last run and ledger integrity.
* Users: search, enable or disable, change role, unlock, record deposits.
* All payments, general ledger (accounts and journal) and reconciliation runs.
* Reports for any date range:
  * Payments: by status and by day.
  * Account balances: opening, debits, credits, closing.
  * Reconciliation outcomes.
* CSV exports: payments, wallet statement, journal, balances and reconciliation records. Exports are protected against spreadsheet formula injection.

---

## 2. Architecture

```
Browser (Angular SPA)  ──HTTP/JSON, session cookie, CSRF header──►  Spring Boot
                                                                      ├─ security   (SecurityConfig, SessionUserFilter)
                                                                      ├─ user       (auth, profile, admin users, bootstrap admin)
                                                                      ├─ ledger     (LedgerService: the only class that changes balances)
                                                                      ├─ payment    (PaymentService: create, cancel, settle, search)
                                                                      ├─ reconciliation (CSV parser, ReconciliationService)
                                                                      ├─ report     (dashboards, reports, CSV)
                                                                      ├─ event      (transactional outbox, optional Kafka relay)
                                                                      └─ common     (errors, paging, money, CSV)
                                                                              │ JPA / JDBC
                                                                              ▼
                                                                         PostgreSQL 16 (Flyway migrations)
```

Code layout:

* Backend: `src/main/java/com/finledger/<module>`.
* Migrations: `src/main/resources/db/migration`.
* Frontend:
  * `web/src/app/core`: API client, auth, guards, shared UI.
  * `web/src/app/pages`: one TypeScript and HTML file per screen.
  * `web/src/styles.css`: the stylesheet.

---

## 3. Prerequisites

| Tool | Version | Used for |
|---|---|---|
| Java JDK | 21 or newer | backend |
| Maven | 3.9+ | backend build |
| Node.js | 20.19+ or 22 | Angular build and dev server |
| PostgreSQL | 15 or 16 | database (or use Docker) |
| Docker | any recent | `docker compose`, and the test suite (Testcontainers) |
| IDE | VS Code (Extension Pack for Java, Angular Language Service) or Eclipse (Spring Tools) | development |

---

## 4. Configuration

Every setting comes from an environment variable. Nothing secret is stored in the repository.

| Variable | Default | Meaning |
|---|---|---|
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `finledger` | PostgreSQL location |
| `DB_URL` | built from the three above | full JDBC URL (overrides them) |
| `DATABASE_URL` | — | alternative to all `DB_*` variables: a `postgresql://user:password@host:port/db` URL as given by Render; ignored when `DB_URL` is set |
| `DB_USERNAME` | `finledger` | database user |
| `DB_PASSWORD` | **none: required** | database password; the app will not start without it |
| `FINLEDGER_ADMIN_EMAIL`, `FINLEDGER_ADMIN_PASSWORD` | empty | create the first administrator at startup (see §6) |
| `FINLEDGER_ADMIN_NAME` | `Administrator` | display name of that administrator |
| `SESSION_COOKIE_SECURE` | `false` | set `true` when served over HTTPS |
| `PORT` | `8080` | HTTP port |
| `EVENTS_ENABLED` | `false` | enable the Kafka relay (also set `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SPRING_DATA_REDIS_HOST`) |

Copy `.env.example` to `.env` and change every value. `.env` is ignored by git.

---

## 5. Running the application

### Option A: everything in Docker (quickest)

```sh
cp .env.example .env        # then edit: set DB_PASSWORD and the admin email/password
docker compose up --build
```

Open <http://localhost:8081>. The database data is kept in the `pgdata` volume. If port 5432 is already in use on your machine, set `DB_HOST_PORT` in `.env`.

### Option B: local development (backend and frontend separately)

1. Start PostgreSQL. Use your own installation or `docker compose up -d db`. If you use your own installation, create the user and database:

   ```sql
   CREATE USER finledger WITH PASSWORD 'choose-a-password';
   CREATE DATABASE finledger OWNER finledger;
   ```

2. Run the backend. Flyway creates the tables on first start.

   ```sh
   export DB_PASSWORD='choose-a-password'
   export FINLEDGER_ADMIN_EMAIL='admin@example.com'
   export FINLEDGER_ADMIN_PASSWORD='Choose-a-strong-pass-1'
   mvn spring-boot:run
   ```

3. Run the frontend. It proxies `/api` to `localhost:8080`.

   ```sh
   cd web
   npm ci
   npm start                   # http://localhost:4200
   ```

### Production build (single jar serving UI and API)

```sh
(cd web && npm ci && npm run build)
cp -r web/dist/desk/browser/. src/main/resources/static/
mvn -DskipTests package
java -jar target/finledger.jar
```

---

## 6. Creating the initial administrator

No administrator account is built into the code. At startup, if **no administrator exists** and both `FINLEDGER_ADMIN_EMAIL` and `FINLEDGER_ADMIN_PASSWORD` are set, FinLedger creates that administrator. The password needs 8–72 characters with at least one letter and one digit. If a user with that email already exists, they are promoted instead. Once an administrator exists, the variables are ignored, so you can remove them after the first start.

Administrators can promote other users from **Users → Make admin**.

### Demonstration walkthrough

1. Sign in as the administrator.
2. In a private window, register a customer account. The new wallet balance is ₹0.00.
3. As the administrator: **Users → Deposit** ₹50,000 to the customer.
4. As the customer: **Payments → New payment** (for example ₹2,500 to "Atlas Logistics"). The wallet shows ₹47,500 and the payment is *Processing*. Open it to see the two journal lines.
5. Try a payment larger than the balance: it is recorded as *Failed* and no money moves.
6. As the administrator, upload a settlement file, for example:

   ```csv
   reference,amount,settlement_date
   PAY-100001,2500.00,2026-12-27
   PAY-999999,10.00,2026-12-27
   ```

   Use the references from the payment list. The run shows *Matched*, *Not found* and any *Missing in file* payments. Upload the same file again to see the duplicate-file protection. Choose *Reprocess* to see *Already settled* and confirm that no second ledger entry appears.
7. Resolve exceptions with a note. Then check **Ledger → integrity**, **Reports** and the CSV exports.

---

## 7. Tests

The tests run against a **real PostgreSQL 16** started by Testcontainers, using the production Flyway migrations, so **Docker must be running**. No in-memory database is used.

```sh
mvn test      # unit and integration tests
mvn verify    # also runs OutboxRelayIT (starts Kafka and Redis containers)
```

| Test class | Covers |
|---|---|
| `AuthenticationTest` | registration, BCrypt hashing, login/logout, lockout, CSRF, profile and password change |
| `BrowserSessionFlowTest` | the Angular flow over real HTTP: CSRF cookie → register → session → logout |
| `AuthorizationTest` | 401/403 rules, admin-only endpoints, ownership (users cannot see others' payments), live disable/promote |
| `LedgerTest` | debit/credit postings, deposit idempotency, integrity check, DB trigger rejecting unbalanced entries, append-only journal, non-negative balances |
| `PaymentTest` | creation, validation, idempotent replay, key conflicts, 40 concurrent retries → one payment, overdraft race, rollback, cancellation, search filters |
| `ReconciliationTest` | every outcome, settlement postings, duplicate-file refusal, reprocessing without duplicate entries, review workflow, invalid files |
| `SettlementCsvParserTest`, `CsvTest` | CSV validation rules and CSV-injection-safe export (no database) |
| `ReportTest` | dashboards, date filters, balance report opening/closing, CSV exports scoped to the user |
| `DatabaseSchemaTest` | the app runs on PostgreSQL with Flyway migrations and triggers in place |
| `OutboxRelayIT` | optional Kafka relay including the dead-letter topic |

---

## 8. Main API endpoints

| Method and path | Role | Purpose |
|---|---|---|
| `GET /api/auth/csrf`, `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me` | public / any | authentication |
| `PUT /api/profile`, `POST /api/profile/password` | user | profile |
| `GET /api/dashboard`, `GET /api/ledger/account`, `GET /api/ledger/statement` | user | own wallet |
| `POST /api/payments` (header `Idempotency-Key`), `GET /api/payments`, `GET /api/payments/{id}`, `POST /api/payments/{id}/cancel` | user (own) / admin | payments |
| `GET /api/reports/payments[.csv]`, `GET /api/reports/statement.csv` | user | own reports |
| `GET /api/admin/stats`, `GET/PATCH /api/admin/users`, `POST /api/admin/deposits` | admin | administration |
| `GET /api/admin/payments`, `GET /api/admin/ledger/{accounts,entries,integrity}` | admin | monitoring |
| `POST /api/admin/reconciliation/runs` (multipart `file`, `reprocess`), `GET …/runs`, `GET …/records`, `POST …/records/{id}/resolve` | admin | reconciliation |
| `GET /api/admin/reports/{payments,balances,reconciliation}[.csv]`, `GET /api/admin/reports/journal.csv` | admin | reports |

Errors always have the same JSON shape: `{status, code, message, fields, details}`. Stack traces are never returned.

---

## 9. Deployment notes

* `render.yaml` defines the Docker web service **and a free PostgreSQL 16 database** (`finledger-db`, Oregon), and links the database's connection string to the service as `DATABASE_URL`. Render generates `FINLEDGER_ADMIN_PASSWORD`; reveal it in the service's *Environment* tab to sign in as the admin. Set `FINLEDGER_ADMIN_EMAIL` there too. A free Render database expires 30 days after creation unless upgraded.
* `web/vercel.json` serves the Angular build on Vercel and forwards `/api` to the Render service on the same origin, so the session cookie works.
* Sessions are held in server memory. Run one instance, or add Spring Session JDBC before scaling out.

## 10. Known limitations

* Single currency (INR); no foreign exchange.
* Deposits are recorded manually by an administrator; there is no live bank integration.
* Settlement files are processed synchronously, and a run holds the clearing-account lock while it executes.
* No email verification or password-reset email (there is no mail server).
