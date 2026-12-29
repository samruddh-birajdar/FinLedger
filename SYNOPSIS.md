# Synopsis

## Project title

**FinLedger: Financial Ledger and Payment Reconciliation System**

Individual project. Backend: Java (Spring Boot). Database: PostgreSQL. Frontend: HTML, CSS and JavaScript (Angular / TypeScript). IDE: VS Code or Eclipse.

---

## 1. Introduction

Any organisation that collects or pays out money has to answer two questions every day:

1. *Where is every rupee right now?*
2. *Does our record of payments agree with what the bank actually did?*

Accounting answers the first question with **double-entry bookkeeping**. Every transaction is recorded as at least one debit and one credit of equal value, so the books always balance. Operations teams answer the second with **reconciliation**. They compare the bank's settlement report line by line against internal records and investigate every difference.

FinLedger is a web application that brings both ideas together for a small payments operation. Customers keep a rupee wallet and make payments to external payees. Each movement of money is written to an append-only double-entry ledger. Administrators record deposits and upload the bank's settlement file. The system then matches the file against the payments awaiting settlement, settles the ones that agree and lists every exception for review.

## 2. Problem statement

Small businesses and student-scale payment services often track payments in spreadsheets or in a single "balance" column. This causes recurring problems:

* **Inconsistent balances.** Updating a balance without a matching entry elsewhere lets money "appear" or "disappear". Simultaneous updates can overwrite each other.
* **Duplicate payments.** A network timeout followed by a retry can pay the same invoice twice.
* **Overdrafts.** Without row-level locking, two concurrent payments can both pass a balance check.
* **Manual reconciliation.** Comparing a bank file with internal records by hand is slow and error-prone. Amount differences, unknown references and missing settlements are easy to miss.
* **No audit trail.** Edited or deleted records make it impossible to explain how a balance was reached.

## 3. Objectives

1. Implement a **double-entry ledger** in which debits always equal credits. The database itself must reject any unbalanced or modified entry.
2. Provide **secure user management**: registration, hashed passwords, sessions, role-based access (customer and administrator) and account lockout.
3. Let customers **create, track, search and cancel payments**, with **idempotency** so that retries never pay twice and **locking** so that balances never go negative.
4. Let administrators **upload bank settlement CSV files** and reconcile them automatically. Matches, amount mismatches, unknown references, duplicates, invalid rows and payments missing from the file must all be identified. Reprocessing must be safe.
5. Provide a **review workflow** for reconciliation exceptions.
6. Provide **dashboards, reports with date filters and CSV exports**.
7. Use **PostgreSQL** with versioned migrations, constraints, indexes and triggers.
8. Back the important behaviour with **automated tests** that run against a real PostgreSQL database.

## 4. Scope

**In scope**
* A single currency (INR) with amounts to two decimal places.
* Two roles: customer (USER) and administrator (ADMIN).
* Wallet deposits recorded by an administrator.
* Payments from a wallet to an external payee, and their cancellation.
* Settlement-file reconciliation (CSV) with review of exceptions.
* Reports, CSV export and an administrative dashboard.
* A responsive web interface for desktop and mobile browsers.

**Out of scope**
* Live integration with real banks or payment gateways.
* Multi-currency and foreign exchange.
* Email or SMS notifications and password reset by email.
* Card payments or KYC verification.

## 5. Proposed system

FinLedger is a three-tier web application:

* **Presentation tier.** An Angular single-page application with HTML templates, CSS and TypeScript compiled to JavaScript. It has screens for sign-in, registration, dashboard, payments, ledger statement, reports and profile, plus administration: overview, users, all payments, general ledger and reconciliation.
* **Application tier.** A Spring Boot REST API in Java 21. Spring Security provides session authentication, CSRF protection and role checks. Business rules live in services: `LedgerService`, `PaymentService` and `ReconciliationService`, each running in a database transaction.
* **Data tier.** PostgreSQL 16 with a schema created by Flyway migrations. Constraints and triggers enforce the ledger rules independently of the application code.

### Key design decisions

| Concern | Approach |
|---|---|
| Double entry | Journal entry + journal lines; debits = credits checked in Java **and** by a deferred PostgreSQL constraint trigger at commit |
| Immutability | Triggers reject UPDATE/DELETE on journal tables; corrections are reversal entries |
| Concurrency | `SELECT … FOR UPDATE` on accounts in ascending id order (no lost updates, no deadlocks) |
| Duplicate prevention | `Idempotency-Key` per request (unique per user); unique `(entry_type, source_id)` per posting |
| Overdraft | Balance check under lock, and a `CHECK (balance >= 0)` constraint |
| Reconciliation safety | Whole file in one transaction; SHA-256 duplicate-file detection; status checks before settlement |
| Security | BCrypt, HttpOnly session cookie, CSRF token, role-based URL rules, ownership checks, generic error messages |

## 6. Modules

1. **Authentication and user management.** Register, login, logout, profile, password change, lockout and the bootstrap administrator. Admins can enable or disable users, change roles and unlock accounts.
2. **Ledger.** Chart of accounts, journal posting, wallet statement with running balance, general journal, deposits and integrity check.
3. **Payments.** Create (with idempotency), cancel (reversal), search, filter, sort, page and view details with postings.
4. **Reconciliation.** CSV validation, matching, outcome classification, settlement posting, duplicate-file protection, reprocessing and exception review.
5. **Reports and dashboard.** Customer dashboard, admin statistics, payment, balance and reconciliation reports, and CSV exports.
6. **Event outbox (optional).** Payment events written in the same transaction and optionally relayed to Kafka.

## 7. Hardware and software requirements

**Development machine (minimum)**
* Dual-core 64-bit CPU, 8 GB RAM (Docker and IDE), 5 GB free disk.
* Windows 10/11, macOS or Linux.

**Software**

| Item | Version |
|---|---|
| Java Development Kit | 21 or newer |
| Apache Maven | 3.9+ |
| Node.js and npm | Node 20.19+ or 22 |
| PostgreSQL | 15 or 16 |
| Docker Desktop / Engine | recent (for docker compose and tests) |
| IDE | VS Code (Java and Angular extensions) or Eclipse with Spring Tools |
| Browser | current Chrome, Edge, Firefox or Safari |

## 8. Preliminary database design

| Table | Purpose | Key columns and constraints |
|---|---|---|
| `users` | accounts | `email` unique and lower-case; `role` ∈ {USER, ADMIN}; `password_hash` (BCrypt); lockout fields |
| `accounts` | chart of accounts | `code` unique; `type` ∈ {ASSET, LIABILITY}; `owner_id` unique FK→users; `balance ≥ 0` |
| `deposits` | admin deposits | `reference` unique; `(created_by, idempotency_key)` unique; `amount > 0` |
| `payments` | customer payments | `reference` unique; `(user_id, idempotency_key)` unique; `status` ∈ {PROCESSING, SETTLED, CANCELLED, FAILED} |
| `journal_entries` | posting header | `entry_type`; `(entry_type, source_id)` unique; append-only trigger |
| `journal_lines` | debits and credits | FK→entry, FK→account; `direction`; `amount > 0`; `balance_after`; deferred balance trigger |
| `reconciliation_runs` | one per processed file | SHA-256 `file_hash`; outcome counters; `reprocess_of` FK |
| `reconciliation_records` | one per row or missing payment | `outcome`; `review_status` ∈ {NOT_REQUIRED, OPEN, RESOLVED}; review note, reviewer |
| `outbox_events` | integration events | `event_id` PK; `sent`, `attempts`, `due` |

Relationships:
* A user has one wallet account.
* A user has many payments.
* An account has many journal lines.
* A journal entry has two or more lines.
* A run has many records, and a record optionally references a payment.

Full diagrams based on the implemented schema, the ER diagram and the DFDs, are in `documentation/diagrams/` (see `documentation/diagrams/README.md`).

## 9. Expected outcomes

* A working web application, running on PostgreSQL, that demonstrates:
  * secure role-based access;
  * a ledger that always balances;
  * payments that cannot be duplicated or overdrawn;
  * automated reconciliation of real CSV settlement files with a review workflow.
* Reports and CSV exports usable by an operations team.
* An automated test suite that checks the key financial rules (balancing, idempotency, concurrency, rollback, reconciliation) against a real database.
* Documentation: README, project report and this synopsis.

## 10. References

1. Pacioli, L. (1494). *Summa de arithmetica, geometria, proportioni et proportionalità* — the first published description of double-entry bookkeeping.
2. Kleppmann, M. (2017). *Designing Data-Intensive Applications*. O'Reilly Media. Chapter 7 covers transactions.
3. Fowler, M. (2002). *Patterns of Enterprise Application Architecture*. Addison-Wesley.
4. Spring Boot Reference Documentation — https://docs.spring.io/spring-boot/
5. Spring Security Reference: authentication, session management and CSRF — https://docs.spring.io/spring-security/reference/
6. PostgreSQL 16 Documentation: transaction isolation, explicit locking, triggers — https://www.postgresql.org/docs/16/
7. Flyway Documentation — https://documentation.red-gate.com/flyway
8. Angular Documentation — https://angular.dev/
9. OWASP Cheat Sheet Series: Authentication, Password Storage, CSRF Prevention, CSV Injection — https://cheatsheetseries.owasp.org/
10. Testcontainers for Java — https://java.testcontainers.org/
11. IETF draft "The Idempotency-Key HTTP Header Field" (draft-ietf-httpapi-idempotency-key-header).
