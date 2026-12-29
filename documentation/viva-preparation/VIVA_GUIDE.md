# FinLedger — Architecture explanations and viva preparation

Each section starts with a one-paragraph explanation in plain words, then lists the exact files to point at. The question bank is in §15. Everything here describes code in this repository; nothing is aspirational.

---

## 1. Overall architecture

FinLedger is a **three-tier web application** (Fig. 1):

1. **Presentation tier:** an Angular single-page application in the browser. It shows pages and calls the API.
2. **Application tier:** a Spring Boot (Java 21) REST API. It enforces security and business rules.
3. **Data tier:** PostgreSQL 16. It stores everything and enforces the most important rules again with constraints and triggers.

Inside the backend, a request passes through **Security filters → Controller → Service → Repository → database**. Controllers only translate HTTP to Java calls. Services hold the business logic and the transactions. Repositories (Spring Data JPA) talk to the database. The code is organised **by feature**: `user`, `ledger`, `payment`, `reconciliation`, `report`, `event`, plus `security` and `common`.

*Point at:* `src/main/java/com/finledger/`, `documentation/diagrams/svg/13-architecture.svg`.

## 2. Angular frontend

* Angular 20 with **standalone components** and **signals** for state.
* `core/api.ts`: one typed method per REST endpoint.
* `core/auth.ts`: the signed-in user as a signal; route guards `authGuard`, `adminGuard`, `guestGuard`; an HTTP interceptor that returns to the sign-in page on 401.
* `pages/`: one component per screen, each with its own HTML template; styles are in `src/styles.css`.
* CSRF: Angular's `HttpClient` reads the `XSRF-TOKEN` cookie and sends it as the `X-XSRF-TOKEN` header (`withXsrfConfiguration` in `app.config.ts`).
* Every page has loading, empty and error states; forms validate before sending and also show the server's field messages.
* The guards are only for convenience. **Security is enforced on the server**: a hidden button does not protect anything.

## 3. Java and Spring Boot backend

* **Spring Boot 3.5**: auto-configuration, embedded Tomcat, configuration from environment variables.
* **Spring Web**: REST controllers return JSON.
* **Spring Data JPA / Hibernate 6**: entities such as `Payment` and `Account` map to tables; repositories generate queries.
* **Bean Validation**: `@NotBlank`, `@Pattern`, `@DecimalMax` and similar annotations on request records validate input.
* **Spring Security 6.5**: authentication, sessions, CSRF and role checks.
* **Flyway**: database migrations.
* Dependency injection by constructor: for example `PaymentService` receives `LedgerService`, which makes classes easy to test.

## 4. REST APIs

| Area | Endpoints (method and path) | Access |
|---|---|---|
| Auth | `GET /api/auth/csrf`, `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout` | public / signed in |
| Profile | `PUT /api/profile`, `POST /api/profile/password` | signed in |
| Payments | `POST /api/payments` (header `Idempotency-Key`), `GET /api/payments`, `GET /api/payments/{id}`, `POST /api/payments/{id}/cancel` | signed in (own payments only) |
| Ledger | `GET /api/ledger/account`, `GET /api/ledger/statement` | signed in |
| Reports | `GET /api/dashboard`, `GET /api/reports/payments[.csv]`, `GET /api/reports/statement.csv` | signed in |
| Admin users | `GET /api/admin/users`, `PATCH /api/admin/users/{id}` | ADMIN |
| Admin ledger | `GET /api/admin/ledger/accounts`, `…/accounts/{id}/statement`, `…/entries`, `…/integrity`, `POST /api/admin/deposits` | ADMIN |
| Admin payments | `GET /api/admin/payments` | ADMIN |
| Reconciliation | `POST /api/admin/reconciliation/runs` (multipart), `GET …/runs`, `GET …/runs/{id}`, `GET …/records`, `POST …/records/{id}/resolve`, `GET …/template.csv` | ADMIN |
| Admin reports | `GET /api/admin/stats`, `/api/admin/reports/payments[.csv]`, `/journal.csv`, `/balances[.csv]`, `/reconciliation[.csv]` | ADMIN |

The API is **REST-style**: resources are nouns (`/payments/{id}`), HTTP methods express the action, and status codes carry meaning (201 created, 200 OK, 400 invalid, 401 not signed in, 403 forbidden, 404 not found, 409 conflict, 422 business rule failed).

## 5. PostgreSQL database

* Nine application tables (see `documentation/database/DATABASE_DESIGN.md`) plus Flyway's `flyway_schema_history`.
* Money is `NUMERIC(19,2)`, never `float`, so ₹0.10 + ₹0.20 is exactly ₹0.30.
* The database enforces the critical rules itself: a balancing trigger, append-only triggers, `CHECK (balance >= 0)` and unique keys against duplicates.
* Why PostgreSQL: the university requires it; it offers ACID transactions, row-level locking (`SELECT … FOR UPDATE`), deferrable constraint triggers and partial indexes.

## 6. Authentication and role-based authorisation

* **Registration:** the password must have 8–72 characters with at least one letter and one digit. It is hashed with **BCrypt** (salted, deliberately slow), and the hash is stored, never the password.
* **Login:** `AuthService.authenticate` checks the BCrypt hash. If the email is unknown, it still spends the same BCrypt time and returns the same message, so an attacker cannot discover which emails exist. After 5 failures the account is locked for 15 minutes.
* **Session:** after login the session id is **rotated** (against session fixation) and stored in an **HttpOnly** cookie `JSESSIONID` that JavaScript cannot read (against theft by XSS). Logout invalidates it.
* **CSRF:** because the browser sends cookies automatically, every state-changing request must also carry the `X-XSRF-TOKEN` header copied from the `XSRF-TOKEN` cookie. Another website cannot read that cookie, so it cannot forge requests.
* **Authorisation, in three layers:**
  1. URL rules in `SecurityConfig`: `/api/admin/**` requires role ADMIN, every other `/api/**` requires sign-in.
  2. Ownership checks in services: `PaymentService.visible` returns **404** when a customer asks for someone else's payment, so its existence is not revealed.
  3. `SessionUserFilter` reloads the user on every request, so disabling or promoting a user takes effect immediately.

## 7. Payment processing

1. The customer submits payee, account, amount and an Idempotency-Key.
2. `PaymentService.create` locks the wallet and clearing accounts (`SELECT … FOR UPDATE`, in id order).
3. If a payment with the same key exists: same details means it is returned (replay); different details means **409**.
4. If the balance is too low, it is saved as **FAILED** (no posting) and the API returns **422**.
5. Otherwise it is saved as **PROCESSING** and posts **Dr Wallet / Cr Clearing**; an outbox event is recorded; then COMMIT.
6. Later, reconciliation moves it to **SETTLED** (Dr Clearing / Cr Bank), or the customer may **CANCEL** it while still processing (Dr Clearing / Cr Wallet).

See Figs. 4, 10, 12 and 14.

## 8. Double-entry bookkeeping

* Every financial event is recorded as a **journal entry** with at least two **lines**; the total of debit lines equals the total of credit lines.
* An **asset** (SYS-BANK) increases with a debit. A **liability** (wallets, clearing) increases with a credit.
* Therefore at all times: **Bank = Σ Wallets + Clearing** (assets = liabilities).
* Why it matters: an error cannot silently change a balance. The two sides would no longer agree, and the integrity check reports it.
* FinLedger never edits history. A cancellation is a **new reversal entry**, which gives a complete audit trail.

Use the worked example in `DATABASE_DESIGN.md` §6.3; it contains real numbers from the walkthrough.

## 9. Payment reconciliation

**Reconciliation** means comparing our records with the bank's and explaining every difference. FinLedger matches each settlement row to a payment by **reference** and classifies it:

| Outcome | Meaning | Ledger effect | Review |
|---|---|---|---|
| MATCHED | Processing payment, same amount | Settled: Dr Clearing, Cr Bank | not required |
| ALREADY_SETTLED | Settled before, same amount (reprocess) | none | not required |
| AMOUNT_MISMATCH | Processing payment, different amount | none (stays processing) | OPEN |
| NOT_FOUND | Reference unknown to FinLedger | none | OPEN |
| DUPLICATE_IN_FILE | Reference repeated in the same file | none | OPEN |
| INVALID_ROW | Row cannot be read | none | OPEN |
| INVALID_STATE | Cancelled/failed payment, or settled at a different amount | none | OPEN |
| MISSING_IN_FILE | Processing payment the bank did not report | none | OPEN |

An administrator resolves OPEN records with a note.

## 10. CSV processing (`SettlementCsvParser`)

* **Encoding:** the content must be strict UTF-8 (invalid bytes are rejected); a byte-order mark is removed.
* **Header:** must be `reference,amount` or `reference,amount,settlement_date` (case-insensitive).
* **Limits:** at most 1 MB (Spring multipart setting) and 10,000 rows.
* **Row rules:** reference `[A-Z0-9-]{1,30}` (upper-cased); amount positive, at most 2 decimals, at most ₹1,00,00,000; date ISO `YYYY-MM-DD`, not in the future.
* **Two error levels:** file-level problems reject the upload with 400 and save nothing (`EMPTY_FILE`, `INVALID_HEADER`, `INVALID_ENCODING`, `TOO_MANY_ROWS`, `NO_ROWS`). Row-level problems become `INVALID_ROW` records, so one bad line does not block the valid rows.
* **Duplicate files** are detected by the **SHA-256 hash** of the content, not the file name, so a renamed copy is still detected.

## 11. Database transactions

* `@Transactional` on service methods: Spring opens a transaction before the method and commits after it. On a runtime exception it **rolls back**.
* **ACID:**
  * *Atomicity*: the payment, entry, lines, balances and event are saved together or not at all.
  * *Consistency*: constraints and the deferred trigger.
  * *Isolation*: row locks.
  * *Durability*: PostgreSQL's write-ahead log.
* **Pessimistic locking** (`SELECT … FOR UPDATE`) is used for balances because two payments must never read the same old balance. Locks are always taken in **ascending account id order** to avoid deadlocks.
* **Optimistic locking** (`@Version`) additionally protects users, accounts and payments from lost updates.
* `Propagation.MANDATORY` on `PaymentService.settle` and `LedgerService.openWallet` means they *must* run inside the caller's transaction and cannot accidentally commit on their own.

## 12. Error handling

* Services throw `ApiException(status, code, message)` for business errors, e.g. `INSUFFICIENT_FUNDS` (422) or `DUPLICATE_FILE` (409).
* `GlobalExceptionHandler` turns every exception into one JSON shape, `{timestamp, status, code, message, fields, details}`:
  * validation errors become 400 with a message per field;
  * database constraint violations and lock failures become 409;
  * anything unexpected becomes 500 with a generic message. The full error is logged on the server but never sent to the client (no stack traces).
* Exceptions are never swallowed silently; `SettlementCsvParserTest.apiExceptionsAreThrownNotSwallowed` tests this.
* Logs contain ids and references, never passwords or tokens.

## 13. Testing

* **56 automated tests** in 11 classes, all passing (run of 29-12-2026), plus `OutboxRelayIT` with `mvn verify`.
* **Integration tests** start a real **PostgreSQL 16** in Docker via **Testcontainers** and apply the real Flyway migration, so the triggers and constraints are tested too. H2 is not used.
* **MockMvc** tests the HTTP layer with real security filters. `BrowserSessionFlowTest` uses a real HTTP client with cookies.
* **Concurrency tests:** 40 parallel retries with one key, and 8 parallel payments that would overdraw.
* **Database attack tests:** SQL that tries to unbalance, edit or overdraw the ledger is rejected.
* Test-case table: `documentation/test-cases/TEST_CASES.md`.

## 14. Deployment

| Part | Where (free tiers) | How |
|---|---|---|
| Frontend | Vercel, project `finledger-sb24`, https://finledger-sb24.vercel.app | Builds `web/` automatically on every push to `main` that changes `web/`; `vercel.json` rewrites `/api/*` to Render, so the browser sees one origin and the cookies work |
| Backend | Render web service `finledger-sb24` (Docker) | 3-stage `Dockerfile`: Node builds Angular → Maven builds the jar → JRE 21 runs it as a non-root user |
| Database | Render PostgreSQL 16 `finledger-db` (free; expires 27-01-2027 unless upgraded) | Linked as `DATABASE_URL`; the app converts it to JDBC (`DatabaseUrlEnvironmentPostProcessor`) |
| Local | `docker compose up --build` | PostgreSQL 16 + app at http://localhost:8081; secrets in `.env` (not committed) |

No secret is in the source code; everything comes from environment variables. The first administrator is created from `FINLEDGER_ADMIN_EMAIL` / `FINLEDGER_ADMIN_PASSWORD`.

---

## 15. Likely examiner questions and answers

### Concept and motivation

**Q1. What problem does FinLedger solve?**
Payments can be duplicated, overdraw a balance, or be settled by the bank for a different amount. Spreadsheets cannot prove their balances are right and are matched by hand. FinLedger records money with double-entry bookkeeping, prevents duplicates and overdrafts, and reconciles the bank's settlement file automatically, listing every difference for review.

**Q2. What is double-entry bookkeeping, in one sentence?**
Every transaction is recorded as at least one debit and one credit of equal total, so the sum of all debits always equals the sum of all credits.

**Q3. Why is a customer wallet a liability and not an asset?**
From the business's point of view, the customer's money is owed back to the customer. The real money sits in the bank account, which is the asset. So: bank (asset) = wallets + clearing (liabilities).

**Q4. What is the clearing account for?**
It holds payments that have left the wallet but are not yet confirmed by the bank: money "in transit". Settlement moves it out of clearing and out of the bank.

**Q5. Is this a real payment system?**
No. It does not move real money or connect to a bank. The settlement file is uploaded manually, as a CSV in the format the system defines. It models the accounting and reconciliation logic a real system needs.

### Design and database

**Q6. Why PostgreSQL rather than MySQL or MongoDB?**
The university requires PostgreSQL. Technically, financial data needs ACID transactions, exact decimals and row locks, and we also use deferrable constraint triggers and partial indexes. A document store without multi-row transactions would be a poor fit.

**Q7. Why NUMERIC and not double/float?**
Binary floating point cannot represent 0.1 exactly, so rounding errors accumulate. `NUMERIC(19,2)` and Java `BigDecimal` are exact.

**Q8. What normal form are your tables in?**
Third normal form. The stored `accounts.balance` and `journal_lines.balance_after` are deliberate, controlled redundancy for speed and locking; the integrity check proves they equal the journal.

**Q9. How does the database stop an unbalanced journal entry?**
A deferred constraint trigger, `trg_journal_entry_balanced`, runs at COMMIT for each journal entry that received lines. If debits ≠ credits or there are fewer than two lines, it raises an exception and the whole transaction rolls back. It is deferred because the lines are inserted one by one.

**Q10. Why can't you UPDATE or DELETE ledger rows?**
Triggers raise an exception on UPDATE or DELETE of `journal_entries` and `journal_lines`. A financial ledger must be an audit trail; mistakes are corrected with new reversal entries.

**Q11. Why does `journal_entries.source_id` have no foreign key?**
It points to `deposits.id` for DEPOSIT entries and to `payments.id` otherwise. One column cannot have a foreign key to two tables. `UNIQUE(entry_type, source_id)` and the services keep it consistent.

**Q12. What does Flyway do?**
It applies versioned SQL scripts (`V1__initial_schema.sql`) in order at startup and records them with checksums in `flyway_schema_history`. Hibernate only validates the schema. Schema changes are new versioned files, never edits.

### Concurrency, transactions and duplicates

**Q13. Two payments from the same wallet arrive at the same moment. What happens?**
Both lock the wallet with `SELECT … FOR UPDATE`. The second waits until the first commits, then re-reads the new balance. If it is no longer enough, the second becomes FAILED. Our test fires 8 parallel ₹60 lakh payments at ₹1 crore and exactly one succeeds.

**Q14. What is a deadlock and how do you avoid it?**
Two transactions each hold a lock the other needs, so both wait forever. FinLedger always locks accounts in ascending id order, so a circular wait cannot form.

**Q15. What is an Idempotency-Key?**
A unique id the client sends with a request so that repeating the request has the same effect as sending it once. FinLedger stores it with the payment under a unique constraint per user. A retry returns the original payment instead of creating a new one.

**Q16. The user double-clicks Pay. Are two payments created?**
No. The New payment panel generates one key when it opens, so both requests carry the same key. The second finds the first payment and returns it; the database's unique constraint is the final safeguard. `PaymentTest.concurrentRetriesCreateExactlyOnePayment` proves this with 40 parallel requests.

**Q17. What if the server crashes in the middle of a payment?**
The transaction is not committed, so PostgreSQL discards all of it: no payment row, no journal lines, no balance change. The client can safely retry with the same key.

**Q18. Why pessimistic locking here instead of only optimistic locking?**
Balance updates are short and highly contended, and a lost update would be a financial error. Locking the row makes the second request wait instead of failing and retrying. Optimistic `@Version` is also present as extra protection.

### Reconciliation and CSV

**Q19. How do you know a settlement file was already processed?**
We store the SHA-256 hash of its content. The same bytes give the same hash, even under a different file name, and that upload is refused with 409 unless reprocessing is chosen.

**Q20. Can reprocessing settle a payment twice?**
No, for three reasons. A settled payment is classified as ALREADY_SETTLED and not posted. Settling requires status PROCESSING. And `UNIQUE (entry_type, source_id)` rejects a second SETTLEMENT entry.

**Q21. What happens with an amount mismatch?**
Nothing is posted; the payment stays PROCESSING and an OPEN AMOUNT_MISMATCH record shows the expected and reported amounts and the difference. When a corrected file arrives with the right amount, the payment is matched and settled once (tested).

**Q22. What if one row in a 5,000-row file is broken?**
That row becomes an INVALID_ROW record with the reason; the other rows are processed. Only file-level problems, such as a wrong header or encoding, reject the whole file.

**Q23. Why process the whole file in one transaction?**
So a failure halfway through cannot leave half the file applied. Either all results and settlements are saved, or none are, and the file can simply be uploaded again.

**Q24. What is "Missing in file"?**
A payment that is still awaiting settlement, was created before the run started, and does not appear in the file. It flags payments the bank may not have executed.

### Security

**Q25. How are passwords stored?**
As BCrypt hashes. BCrypt adds a random salt and is deliberately slow, so precomputed tables and fast brute force are impractical.

**Q26. What is CSRF and how do you prevent it?**
Cross-site request forgery: another website makes the victim's browser send a request with the victim's cookies. We require an `X-XSRF-TOKEN` header that must match the `XSRF-TOKEN` cookie; another site cannot read our cookie, so it cannot set the header.

**Q27. Why does a customer get 404 and not 403 for another person's payment?**
A 403 would confirm that the payment exists. A 404 reveals nothing.

**Q28. Where are secrets kept?**
Only in environment variables (`.env` locally, which git ignores; the Render dashboard in production). The repository contains only `.env.example` with placeholders.

**Q29. What is CSV (formula) injection and how is it handled?**
A cell starting with `=`, `+`, `-` or `@` can run as a formula when opened in Excel. Our CSV writer quotes every cell and prefixes such values with an apostrophe (OWASP guidance). `CsvTest` checks this.

### Implementation and testing

**Q30. Why Spring Boot and Angular?**
Both are mature, widely used, well documented and fit the university's Java + HTML/CSS/JS requirement. Spring gives transactions, security and data access; Angular gives a structured, typed single-page frontend.

**Q31. How did you test that the database rules really work?**
The integration tests use Testcontainers to start a real PostgreSQL 16 and run the real migration. Some tests deliberately run raw SQL that tries to break the rules (unbalanced entry, UPDATE on the journal, negative balance) and assert that PostgreSQL refuses it.

**Q32. Why not H2 for tests?**
H2 behaves differently from PostgreSQL (no PL/pgSQL triggers, different locking), so passing on H2 would prove little. The project uses PostgreSQL everywhere.

**Q33. What are the limitations?**
* Sessions are in server memory, so a restart signs users out and only one instance can run.
* There is no email verification or password reset, and no real bank integration.
* Files are processed synchronously, up to 10,000 rows.
* Single currency (INR).
* The free hosting sleeps when idle, and the free database expires on 27-01-2027.

**Q34. How would you scale it?**
* Store sessions in the database (Spring Session JDBC) and run several instances behind a load balancer.
* Move reconciliation of large files to a background job.
* Enable the Kafka outbox relay for other services.
* Add read replicas for reports.

**Q35. Explain the transactional outbox.**
Events (for example PAYMENT_CREATED) are inserted into `outbox_events` in the **same transaction** as the ledger change, so an event exists if and only if the change committed. A separate relay later publishes them to Kafka and retries on failure. This avoids "saved but not published" and "published but rolled back". In this deployment the relay is disabled; the events are still recorded.

---

## 16. Verified facts vs. assumptions

| Statement | Status |
|---|---|
| 56 automated tests pass on PostgreSQL 16 | **Verified**: `mvn test`, 29-12-2026 |
| Outbox relay integration test passes | **Verified**: `mvn verify`, 27-12-2026 |
| End-to-end UI flow works on Docker | **Verified**: manual walkthrough, 27-12-2026 (see TEST_CASES.md) |
| Live site responds; auth, CSRF and security headers work | **Verified**: curl checks, 28-12-2026 |
| Admin sign-in and payments on the *live* site | **Not yet verified**: do it yourself before the viva |
| Performance (requests per second, file size limits in practice) | **Not measured**: do not quote numbers |
