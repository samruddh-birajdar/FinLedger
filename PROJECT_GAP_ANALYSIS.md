# FinLedger — Project Gap Analysis

This document records the state of the repository **before** the completion work (commit `b72e44a`), the gaps against the university brief, and the plan that was followed. Section 6 records the completion status after the work.

## 1. What was inspected

| Area | Files | Size |
|---|---|---|
| Backend (Spring Boot 3.5, Java 21) | `src/main/java/demo/*.java` (6 files) | ~330 lines |
| Configuration | `application.properties`, `pom.xml`, `compose.yaml`, `Dockerfile`, `render.yaml` | |
| Tests | `DeskTest.java` (5 tests), `PostgresIT.java` (re-runs DeskTest on PostgreSQL + Kafka/Redis relay test) | |
| Frontend (Angular 20) | one standalone component: `main.ts`, `view.html`, `styles.css`, `data.ts` | ~1,800 lines |
| Deployment | Render (API, Docker), Vercel (Angular, `vercel.json` rewrites) | |

## 2. Existing features (verified by reading the code)

| Feature | Where | Assessment |
|---|---|---|
| Payment creation with two opposite postings (operating −X, settlement +X) | `Ledger.apply` | Works. Balanced, but only two hard-coded accounts per "workspace". |
| Pessimistic locking in a fixed order to serialise concurrent payments | `Ledger.wallet` | Works; good design, kept. |
| Idempotent replay — same reference + same data returns current state, different data → 409 | `Ledger.apply` | Works; kept as a concept (moved to an `Idempotency-Key`). |
| Insufficient-balance check | `Ledger.apply` | Works, but returns a generic 409 with no message. |
| Unique `(workspace, ref)` constraint against duplicate payments | `Item` | Works. |
| Transactional outbox + optional Kafka relay with Redis lease and DLT | `Outbox.java` | Works when enabled (`events.enabled=true`). Kept. |
| Settlement CSV upload via Spring Batch (chunks of 10, restartable) | `SettlementBatch`, `Payments.upload` | Partially works: only sets a status string; max 2,000 characters; an unknown reference **fails the whole job**; batch tables created by `initialize-schema=always`, not by migrations. |
| Manual "compare settlement" for a single payment | `Ledger.reconcile` | Works. |
| Angular UI: payment list with search/filter/sort/paging, ledger view, status report, CSV export, CSV import dialog | `web/src` | Works and is well designed (accessible dialog, keyboard shortcut, responsive CSS). Design language kept. |
| Tests: concurrency, overdraft race, rollback, batch restart, validation, PostgreSQL via Testcontainers | `DeskTest`, `PostgresIT` | Good quality; scenarios ported to the new code. |

## 3. Missing features

| Requirement (brief §3) | Status before |
|---|---|
| A. Registration, login, logout, password hashing, roles, protected routes, profile | **Missing entirely.** The README states "no customer authentication". Users were anonymous HTTP sessions mapped to random workspaces. |
| A. Admin role / authorization checks | **Missing.** |
| B. Proper chart of accounts, debit/credit direction, transaction history with timestamps | **Partial.** Postings had a signed delta, no timestamp, no direction, no journal header, no running balance. |
| B. Deposits / funding | **Missing.** Every workspace started with a fixed ₹1,00,00,000. |
| C. Payment history per user, date filtering, status lifecycle | **Partial.** One `status` string (`Pending/Matched/Mismatch`), no timestamps, no cancellation, no server-side search. |
| D. Missing-record detection (both directions), per-row results, review of exceptions, reprocessing without duplicate ledger entries | **Partial.** Only per-payment status; no stored reconciliation run/records; reconciliation never moved money, so "duplicate ledger entries" could not be tested. |
| E. Admin dashboard (users, transactions, payments, reconciliation, statistics) | **Missing.** |
| F. Reports with date filters and CSV export (transactions, balances, reconciliation) | **Partial.** Client-side status totals and a client-side CSV of the visible list. |
| G. Consistent error responses, validation messages | **Partial.** All business errors were bare `409` with no body. |
| H. Login/registration screens, routing, admin screens | **Missing.** |
| Documentation: SYNOPSIS, PROJECT_REPORT, admin setup | **Missing.** |

## 4. Technical issues and risks

| # | Issue | Severity |
|---|---|---|
| 1 | **Default database was H2** (`spring.datasource.url` defaulted to `jdbc:h2:mem`) and the public deployment ran on H2. PostgreSQL was optional. Violates the compulsory-PostgreSQL rule. | Critical |
| 2 | `spring.jpa.hibernate.ddl-auto=update` — no versioned migrations, no explicit constraints/indexes. | Critical |
| 3 | No authentication or authorization; any visitor could call every endpoint. | Critical |
| 4 | Front end shipped **fixture data** (`data.ts`) and a "local demo" mode that simulated the backend in `sessionStorage`. The brief forbids fake data that makes features appear to work. | High |
| 5 | Seed "historical" payments inserted into every workspace. | High |
| 6 | Money stored as `int`/`long` whole rupees, no paise. | Medium |
| 7 | Settlement upload capped at 2,000 characters and rejects the whole file on one unknown reference. | Medium |
| 8 | Business rule violations returned as `409` without a message; the UI guessed the cause. | Medium |
| 9 | Spring Batch metadata tables created at runtime outside migrations. | Medium |
| 10 | Single package (`demo`) with abbreviated class names (`Item`, `Wallet`, `BaseDesk`) — hard to explain in a viva. | Medium |
| 11 | `render.yaml` provisions no database. | Medium |
| 12 | `load.js`/`benchmarks/k6.txt` describe the old anonymous API. | Low |

## 5. Compliance with university requirements (before)

| Requirement | Before |
|---|---|
| Java backend | ✅ Spring Boot 3.5 / Java 21 |
| PostgreSQL compulsory | ❌ Optional; H2 was the default |
| HTML/CSS/JS front end | ✅ Angular 20 (HTML templates, CSS, TypeScript→JS) |
| VS Code / Eclipse | ✅ Standard Maven + npm project |
| Real-world problem | ✅ Payment reconciliation |
| Modules beyond CRUD | ⚠️ Ledger and reconciliation existed in reduced form; no users/roles/admin/reports |

## 6. Prioritised implementation plan

| Priority | Work | Phase |
|---|---|---|
| P0 | Make PostgreSQL the only runtime database; Flyway migrations with constraints and indexes; `ddl-auto=validate`; environment-variable credentials; `docker-compose.yml`; remove H2 | 2 |
| P0 | Spring Security: BCrypt, session login/logout, CSRF, roles `USER`/`ADMIN`, account lockout, bootstrap admin from env vars | 3 |
| P0 | Double-entry ledger service: chart of accounts, journal entries + lines, debit = credit invariant, fixed lock order, running balances, DB check constraints, integrity check | 3 |
| P1 | Payments: `Idempotency-Key`, lifecycle `PROCESSING → SETTLED / CANCELLED`, `FAILED` on insufficient funds, reversal entries, server-side search/filter/paging | 3 |
| P1 | Reconciliation: CSV validation, stored runs and per-row results (matched, mismatch, not found, duplicate row, invalid row, missing from settlement), settlement postings guarded by a unique key, review workflow, reprocessing | 3 |
| P1 | Admin: users (enable/disable, role), payments, ledger, reconciliation, statistics; deposits | 3 |
| P1 | Reports with date filters and safe CSV export | 3 |
| P1 | Angular: router, guards, login/register, dashboard, payments, ledger, reconciliation, admin, reports, profile; loading/empty/error states; remove fixture data | 4 |
| P1 | Tests on PostgreSQL (Testcontainers): auth, permissions, ledger invariants, idempotency, concurrency, rollback, CSV, reconciliation, reports | 5 |
| P2 | README, SYNOPSIS, PROJECT_REPORT | 6 |

## 7. Completion status (end of work, 28 Dec 2026)

### 7.1 Requirement status

| Requirement | Status | Where |
|---|---|---|
| PostgreSQL as the only runtime database, env-var credentials | ✅ Done | `application.properties`, `docker-compose.yml`, `.env.example` |
| Flyway migration with constraints, indexes, balancing and append-only triggers | ✅ Done | `db/migration/V1__initial_schema.sql` |
| Registration, login, BCrypt, logout, sessions, CSRF, lockout | ✅ Done | `security/`, `user/` |
| Roles USER/ADMIN, protected routes (server and Angular guards) | ✅ Done | `SecurityConfig`, `app.routes.ts` |
| Profile view/edit, change password | ✅ Done | `UserController`, `pages/profile.*` |
| Double-entry ledger, atomic postings, no negative balances, integrity check | ✅ Done | `ledger/` |
| Deposits (admin) | ✅ Done | `DepositService`, Users page |
| Payments: idempotency, FAILED on insufficient funds, cancel/reversal, search/filter/sort/paging | ✅ Done | `payment/`, `pages/payments.*` |
| Reconciliation: CSV validation, matching, mismatches, missing, duplicates, review, safe reprocessing | ✅ Done | `reconciliation/`, `pages/reconciliation.*` |
| Admin dashboard, user management, general ledger | ✅ Done | `pages/admin-*`, `pages/users.*` |
| Reports with date filters and CSV export (formula-injection safe) | ✅ Done | `report/`, `common/Csv` |
| Responsive UI with loading/empty/error states | ✅ Done | `styles.css`, every page |
| Tests on real PostgreSQL | ✅ Done | `src/test/java/com/finledger` |
| README, SYNOPSIS, PROJECT_REPORT | ✅ Done | repository root |

### 7.2 Verification actually performed

* `mvn test`: **51 tests, 0 failures, 0 errors** on PostgreSQL 16 (Testcontainers), 27 Dec 2026. After `DATABASE_URL` support was added, the suite has **56 tests**; it last passed in full on 29 Dec 2026.
* `mvn verify`: additionally ran `OutboxRelayIT` with Kafka and Redis containers. **1 test passed.**
* `npx ng build` (production): succeeds without warnings.
* `docker compose up --build`: PostgreSQL 16 and the app started. Flyway applied V1, and the initial admin was created from environment variables.
* A manual walkthrough in a browser against that stack:
  * registration, including the weak-password message;
  * customer dashboard, admin sign-in and deposit DEP-100001 (₹50,000);
  * payments PAY-100001 and PAY-100002, and the over-balance warning;
  * payment detail with debit/credit lines;
  * settlement upload, with results 1 matched, 1 amount mismatch, 1 not found and 1 invalid row;
  * resolving an exception;
  * the duplicate-file refusal, and a reprocess that gave *already settled* with no second posting;
  * reports and CSV export;
  * the mobile layout at 375 px.
* After the walkthrough the database showed total debits = total credits = ₹55,780.50, and Bank ₹47,500.00 = wallet ₹46,719.50 + clearing ₹780.50.
* The walkthrough found one UI bug: the invisible file input covered the *Reconcile* button. It was fixed in `styles.css` and re-checked.

No performance benchmarks were run for this version, so none are claimed.

### 7.3 Removed from the original code, and why

| Removed | Reason |
|---|---|
| H2 database and `ddl-auto=update` | The university requires PostgreSQL. The schema is now owned by Flyway; tests also use PostgreSQL |
| Spring Batch settlement job | It committed in chunks, so a failure could leave a file half-applied. It was replaced by one atomic transaction per file with stored results |
| Anonymous "workspaces" and the `X-Workspace` header | Replaced by real user accounts and roles |
| `web/src/data.ts` fixture data and the sessionStorage "local demo" mode | The brief forbids fake data that makes features look functional; every screen now uses the API |
| `load.js`, `benchmarks/k6.txt` | Targeted the old, unauthenticated API. The numbers did not describe this version |
| `docs/workspace.png` | Showed the old interface |
| Package `demo` | Split into feature packages under `com.finledger`. The ideas were kept: fixed lock order, idempotent replay, the outbox and Kafka relay |

### 7.4 Known limitations

* Sessions are kept in memory: restarting the app signs everyone out, and only one instance can run. Spring Session JDBC would fix this.
* There is no email verification or password reset.
* Settlement files are processed synchronously, up to 10,000 rows.
* Deployment (done on 28 Dec 2026): Render web service with a free Render PostgreSQL 16 database (`DATABASE_URL`), and the Vercel frontend deployed automatically from GitHub. The free database expires on 27 Jan 2027 unless upgraded, and the free web service sleeps when idle.

### 7.5 Academic documentation package (29 Dec 2026)

The `documentation/` folder contains:
* rendered DFD (levels 0–2), ER, use case, class, sequence, activity, state and architecture diagrams, each with its Mermaid source;
* the database design and data dictionary;
* a 75-case test document with evidence for each result;
* the screenshot checklist;
* the viva guide and the demonstration script.

`PROJECT_REPORT.md` was reorganised into the 27 sections of an SPPU project report.

