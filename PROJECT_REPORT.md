<!-- Front matter: fill in the bracketed fields before printing. -->

<div class="title-page">

# FinLedger: Financial Ledger and Payment Reconciliation System

**A project report submitted in partial fulfilment of the requirements for the degree of**<br>
**Bachelor of Science (Computer Science)**<br>
**Savitribai Phule Pune University**

Semester VI · Major Project · Academic year [2026–27]

<br><br>

Submitted by: **[Student name]** · Seat / roll no.: **[ ]**

Under the guidance of: **[Guide name, designation]**

Department of Computer Science, **[College name, city]**

</div>

---

## Certificate

*[Use the certificate format prescribed by your college: it is normally printed on college letterhead and signed by the guide, the head of department and the external examiner. Do not use this page as is.]*

## Acknowledgement

*[Write your own acknowledgement of your guide, head of department, college and anyone who helped you.]*

## Abstract

FinLedger is a web application that keeps a provably consistent record of money and automatically reconciles it with a bank's settlement report. Customers hold a wallet in Indian rupees and make payments to external payees. Administrators record deposits, upload the bank's settlement file as CSV and review exceptions.

Every movement of money is written to an append-only **double-entry ledger**. Each journal entry must have equal debits and credits, and PostgreSQL enforces this with a deferred constraint trigger, independently of the application. Payments are protected against duplication with an **Idempotency-Key** and unique constraints, and against overdrafts with row-level locks acquired in a fixed order. The **reconciliation** module classifies every settlement row into one of eight outcomes (matched, already settled, amount mismatch, not found, duplicate, invalid row, invalid state, missing in file), settles matched payments atomically, refuses an already-processed file and can safely reprocess one without posting twice.

The system is built with Java 21 and Spring Boot 3.5, PostgreSQL 16 with Flyway migrations, and an Angular 20 frontend. Fifty-six automated tests run against a real PostgreSQL database, including concurrency tests and tests that attack the database directly, and all of them pass. The application is deployed on free tiers of Render and Vercel.

**Keywords:** double-entry bookkeeping, payment reconciliation, idempotency, ACID transactions, PostgreSQL, Spring Boot, Angular.

---

## Table of contents

1. Introduction
2. Problem statement
3. Objectives
4. Scope
5. Existing system
6. Proposed system
7. Literature survey
8. Functional requirements
9. Non-functional requirements
10. Hardware requirements
11. Software requirements
12. System architecture
13. Data flow diagrams
14. Entity-relationship diagram
15. UML diagrams
16. Database design and data dictionary
17. Module descriptions
18. Algorithms and workflow explanations
19. Implementation details
20. Testing methodology
21. Test cases and results
22. Screenshots
23. Results and discussion
24. Limitations
25. Conclusion
26. Future scope
27. Bibliography

**List of figures**

| Figure | Title | Section |
|---|---|---|
| 1 | System architecture and deployment | 12 |
| 2 | DFD Level 0 (context diagram) | 13.1 |
| 3 | DFD Level 1 | 13.2 |
| 4 | DFD Level 2: payment processing | 13.3 |
| 5 | DFD Level 2: reconciliation | 13.4 |
| 6 | Entity-relationship diagram | 14 |
| 7 | Use case diagram | 15.1 |
| 8 | Class diagram: domain model | 15.2 |
| 9 | Class diagram: service layer | 15.2 |
| 10 | Sequence diagram: payment processing | 15.3 |
| 11 | Sequence diagram: CSV reconciliation | 15.4 |
| 12 | Activity diagram: payment processing | 15.5 |
| 13 | Activity diagram: reconciliation | 15.6 |
| 14 | State diagram: payment lifecycle | 15.7 |

---

## 1. Introduction

### 1.1 Background

A payment is not finished when a customer presses *Pay*. The money first leaves the customer's balance. It then sits "in transit" until the bank actually pays the beneficiary, and only the bank's **settlement report** confirms that this happened. Between those steps there are many opportunities for error: a request can be retried and paid twice, two requests can spend the same balance, the bank can settle a different amount, or it can report a payment the business never made.

Accountants have solved the record-keeping half of this problem for over five centuries with **double-entry bookkeeping**: every transaction is written as debits and credits of equal value to at least two accounts, so the total of all debits always equals the total of all credits. Operations teams solve the verification half with **reconciliation**: they compare their own records with the bank's and investigate every difference.

### 1.2 Purpose of the project

FinLedger implements both halves in one web application:

* a **ledger** in which every rupee is accounted for, and which the database itself refuses to leave unbalanced; and
* a **reconciliation** module that reads the bank's settlement CSV, settles the payments it confirms, and lists every exception for a person to review.

### 1.3 Organisation of the report

* Sections 2–7 define the problem, the objectives and scope, and survey existing practice and literature.
* Sections 8–11 state the requirements.
* Sections 12–16 present the design: architecture, data flow diagrams, ER diagram, UML diagrams and the database.
* Sections 17–19 describe the modules, algorithms and implementation.
* Sections 20–23 cover testing and results.
* Sections 24–27 conclude.

Detailed companion documents are in the `documentation/` folder:
* diagram sources (`diagrams/`);
* the full data dictionary (`database/DATABASE_DESIGN.md`);
* the test-case table (`test-cases/TEST_CASES.md`);
* the screenshot checklist (`screenshots/`);
* viva preparation (`viva-preparation/`) and the demonstration script (`demonstration/`).

---

## 2. Problem statement

Small businesses and student-scale payment services often track payments in spreadsheets, or in a single "balance" column in a database table. This leads to recurring problems:

1. **Unprovable balances.** A single balance column can be changed without any matching record, so money can silently appear or disappear, and nothing proves the balance is right.
2. **Duplicate payments.** A network timeout followed by a retry, or a double click, can pay the same invoice twice.
3. **Overdrafts under concurrency.** Without row-level locking, two simultaneous payments can both pass the balance check and together overdraw the account.
4. **Slow, error-prone manual reconciliation.** Comparing the bank's settlement report with internal records by eye misses amount differences, unknown references and payments the bank never settled.
5. **No audit trail.** Records that can be edited or deleted make it impossible to explain how a balance was reached.
6. **No access control.** Anyone with the file can see and change everything.

**Problem statement:** *design and implement a secure, web-based system that records all money movements in a double-entry ledger whose consistency is guaranteed by the database, prevents duplicate and overdrawing payments even under concurrent requests, and automatically reconciles bank settlement files, classifying every discrepancy for review.*

---

## 3. Objectives

1. Implement a **double-entry ledger** in which debits always equal credits; the database itself must reject any unbalanced or modified entry.
2. Provide **secure user management**: registration, hashed passwords, sessions, role-based access (customer and administrator) and account lockout.
3. Let customers **create, track, search and cancel payments**, with **idempotency** so that retries never pay twice, and **locking** so that balances never become negative.
4. Let administrators **upload bank settlement CSV files** and reconcile them automatically, identifying matches, amount mismatches, unknown references, duplicates, invalid rows and payments missing from the file, with safe reprocessing.
5. Provide a **review workflow** for reconciliation exceptions.
6. Provide **dashboards, reports with date filters and CSV exports**.
7. Use **PostgreSQL** with versioned migrations, constraints, indexes and triggers.
8. Back the important behaviour with **automated tests** that run against a real PostgreSQL database.

---

## 4. Scope

**In scope**

* One currency (INR), with amounts to two decimal places.
* Two roles: customer (USER) and administrator (ADMIN).
* Wallet deposits recorded by an administrator.
* Payments from a wallet to an external payee, and their cancellation before settlement.
* Reconciliation of settlement files in CSV format, with review of exceptions.
* Reports, CSV exports and an administrative dashboard.
* A responsive web interface for desktop and mobile browsers.

**Out of scope**

* Live integration with real banks or payment gateways (the settlement file is uploaded manually).
* Multiple currencies and foreign exchange.
* Email/SMS notifications, email verification and password reset by email.
* Card payments and KYC verification.

---

## 5. Existing system

### 5.1 Typical manual practice

In many small organisations, payments are recorded in a spreadsheet with one row per payment and a running "balance" column. Each morning a staff member downloads the bank's settlement report and ticks off matching rows by eye.

### 5.2 Limitations of the existing system

| Problem | Consequence |
|---|---|
| Single-entry records (a balance column) | Nothing proves the balance is right; one typing error silently changes it |
| Records can be edited or deleted | No audit trail; past states cannot be reconstructed |
| No concurrency control | Two people or two requests can spend the same balance |
| No duplicate detection | A retried or double-clicked payment is paid twice |
| Manual matching | Slow; amount differences, unknown references and missing settlements are overlooked |
| No access control | Anyone with the file can see and change everything |

### 5.3 Starting point of this project

FinLedger began as a compact demonstration: a single Java package, an H2 in-memory database by default and anonymous browser "workspaces". It already had several sound ideas, which were kept:
* pessimistic locking in a fixed order;
* idempotent replay of a payment command;
* paired postings;
* a transactional outbox;
* a clean Angular interface.

It lacked users and roles, migrations, deposits, stored reconciliation results and reports, and it shipped fixture data. `PROJECT_GAP_ANALYSIS.md` lists every gap found and how it was closed.

---

## 6. Proposed system

### 6.1 Overview

FinLedger is a three-tier web application.

* **Customers** register and receive a rupee wallet. They make payments to external payees, follow each payment until it is settled, and download their statement.
* **Administrators** manage users, record deposits, monitor all payments and the general ledger, upload bank settlement files, review reconciliation exceptions and run reports.

### 6.2 Advantages over the existing system

| Existing problem | FinLedger solution |
|---|---|
| Unprovable balances | Double-entry journal; balances recomputed from the journal by an integrity check |
| Edits and deletions | Journal is append-only (PostgreSQL triggers); corrections are reversal entries |
| Concurrent spending | Row locks (`SELECT … FOR UPDATE`) in a fixed order; `CHECK (balance >= 0)` |
| Duplicate payments | `Idempotency-Key` per request, unique per user; one posting per (type, document) |
| Manual matching | Automatic reconciliation with eight outcome categories and a review workflow |
| No access control | Login, BCrypt passwords, roles, ownership checks, CSRF protection, lockout |

### 6.3 Feasibility study

* **Technical feasibility.** The system uses only mature, well-documented open-source technology (Java, Spring Boot, PostgreSQL, Angular) that the developer could learn within the semester.
* **Economic feasibility.** All software is free. The application runs on a student laptop with Docker and is deployed on free tiers (Render web service and PostgreSQL, Vercel Hobby).
* **Operational feasibility.** The interface follows familiar web patterns, and validation messages explain how to correct input. An administrator needs no knowledge of SQL.

---

## 7. Literature survey

| # | Source | Contribution relevant to FinLedger | How it is used |
|---|---|---|---|
| 1 | Pacioli (1494), *Summa de arithmetica* | First published description of double-entry bookkeeping: every transaction affects two accounts with equal debit and credit | The journal model (entries with ≥ 2 lines, Σ debit = Σ credit) and the accounting equation Assets = Liabilities |
| 2 | Fowler (1996), *Analysis Patterns*, accounting patterns | Models accounts, entries and transactions as objects; corrections as new entries rather than edits | `Account`, `JournalEntry`, `JournalLine`; reversal entries for cancellation; append-only ledger |
| 3 | Gray and Reuter (1993), *Transaction Processing: Concepts and Techniques* | ACID properties, locking and deadlock avoidance through ordered lock acquisition | Each business operation in one transaction; accounts locked in ascending id order |
| 4 | Kleppmann (2017), *Designing Data-Intensive Applications*, ch. 7 | Isolation levels, lost updates and write skew; explicit locking (`SELECT FOR UPDATE`) as a remedy | Pessimistic row locks on balances; optimistic `@Version` as additional protection |
| 5 | Leach (2017), "Designing robust and predictable APIs with idempotency" (Stripe); IETF HTTPAPI draft *The Idempotency-Key HTTP Header Field* | Clients send a unique key so that a retried request has the same effect as one request | `Idempotency-Key` header, unique `(user_id, idempotency_key)`, replay returns the original payment, conflict on different details |
| 6 | Richardson (2018), *Microservices Patterns*, transactional outbox | Write integration events in the same transaction as the business change; relay them asynchronously | `outbox_events` table and the optional Kafka `OutboxRelay` |
| 7 | Fielding (2000), *Architectural Styles and the Design of Network-based Software Architectures* | REST: resources, uniform interface, statelessness of requests | Resource-oriented API (`/api/payments/{id}`), meaningful HTTP status codes |
| 8 | Provos and Mazières (1999), "A Future-Adaptable Password Scheme" (bcrypt) | Salted, deliberately slow password hashing with an adjustable cost | `BCryptPasswordEncoder` for all passwords |
| 9 | OWASP Cheat Sheet Series: Password Storage, CSRF Prevention, Session Management, CSV Injection | Practical web-security controls | BCrypt, CSRF token header, session-id rotation, HttpOnly cookie, CSV formula neutralisation |
| 10 | PostgreSQL 16 documentation: constraint triggers, `SELECT … FOR UPDATE`, partial indexes | Deferred constraint triggers check a rule at COMMIT | Balancing trigger, append-only triggers, partial outbox index |

**Summary of the survey.** Double-entry bookkeeping provides the *invariant*, transaction-processing theory provides the *mechanism* (atomic transactions, locks, ordered locking), and modern API practice (idempotency keys, outbox) handles *retries and integration*. Existing small-scale tools rarely combine these with automated reconciliation. FinLedger's contribution is to integrate them in one auditable system and to enforce the invariant in the database, not only in application code.

---

## 8. Functional requirements

### 8.1 Actors

* **Visitor:** can register or sign in.
* **Customer (USER):** manages their own wallet and payments.
* **Administrator (ADMIN):** runs operations.

### 8.2 Requirements

| ID | Requirement | Actor |
|---|---|---|
| FR1 | Register with name, email and password; sign in; sign out | Visitor / all |
| FR2 | Lock an account for 15 minutes after five failed sign-ins | System |
| FR3 | View and edit own profile; change password | All |
| FR4 | View wallet balance and statement with running balance, filtered by date | Customer |
| FR5 | Create a payment (payee name, account, amount, description), never twice for one request | Customer |
| FR6 | Reject payments exceeding the balance (stored as FAILED, nothing debited) | System |
| FR7 | Search, filter (status, date, amount), sort and page payments; view details with postings | Customer / Admin |
| FR8 | Cancel a payment that is still awaiting settlement | Customer / Admin |
| FR9 | List, search and filter users; enable/disable; change role; unlock | Admin |
| FR10 | Record a deposit to a customer wallet | Admin |
| FR11 | Upload a settlement CSV; validate format and content | Admin |
| FR12 | Classify each row and each unsettled payment; settle matched payments | System |
| FR13 | Refuse an already processed file unless reprocessing is requested; never post twice | System |
| FR14 | Review and resolve reconciliation exceptions with a note | Admin |
| FR15 | Dashboards; payment, balance and reconciliation reports by date range; CSV export | Customer / Admin |
| FR16 | Ledger integrity check | Admin |

---

## 9. Non-functional requirements

| Category | Requirement | How it is met |
|---|---|---|
| Correctness | No operation may leave the ledger unbalanced | Service validation and the deferred PostgreSQL trigger |
| Reliability | Each business operation is atomic | `@Transactional`; tested rollback |
| Concurrency | Concurrent requests must not duplicate payments or overdraw | Row locks, unique constraints; concurrency tests |
| Security | Hashed passwords, least privilege, no secrets in code, no sensitive data in responses or logs | BCrypt, role rules, ownership checks, CSRF, environment variables, generic error messages |
| Usability | Responsive; loading, empty, success and error states; field-level messages | Angular pages and CSS breakpoints at 1080/900/650 px |
| Maintainability | Modular, testable code; versioned schema | Feature packages, constructor injection, Flyway, 56 automated tests |
| Portability | Runs on any OS with Docker; configuration by environment | `docker-compose.yml`, `Dockerfile`, `.env.example` |
| Auditability | History is never altered | Append-only journal; reviewer and time stored on resolved exceptions |

---

## 10. Hardware requirements

| Purpose | Minimum | Recommended |
|---|---|---|
| Development and local demonstration | 64-bit dual-core CPU, 8 GB RAM (Docker and IDE), 5 GB free disk | Quad-core CPU, 16 GB RAM, SSD |
| Client (user) | Any device with a current web browser; screens from 375 px wide | Desktop or laptop for administrators |
| Hosted demonstration | Render free web service and free PostgreSQL (0.1 CPU, 256 MB RAM, as shown by Render on 28-12-2026); Vercel Hobby | — |

---

## 11. Software requirements

| Layer | Software | Version used |
|---|---|---|
| Language | Java (JDK) | Java 21 target (developed on JDK 25) |
| Backend framework | Spring Boot (Web, Data JPA, Validation, Security) | 3.5.16 (Spring Security 6.5.11, Hibernate 6.6) |
| Database | PostgreSQL | 16 |
| Migrations | Flyway | 11.7.2 |
| JDBC driver | PostgreSQL JDBC | 42.7.11 |
| Frontend | Angular, TypeScript, HTML5, CSS3 | Angular 20, TypeScript 5.9 |
| Build tools | Apache Maven; Node.js and npm | Maven 3.9+; Node 22 (Docker build) |
| Testing | JUnit 5, Spring Boot Test, MockMvc, AssertJ, Testcontainers | Testcontainers 1.21.4 |
| Containers | Docker Engine / Desktop, Docker Compose | recent |
| IDE | VS Code (Java and Angular extensions) or Eclipse with Spring Tools | — |
| Optional | Apache Kafka, Redis (outbox relay) | via Testcontainers in `OutboxRelayIT` |
| OS | Windows 10/11, macOS or Linux | Linux used for development |

---

## 12. System architecture

![Fig. 1: System architecture and deployment](documentation/diagrams/svg/13-architecture.svg)

*Fig. 1: System architecture and deployment.*

FinLedger follows a **layered three-tier architecture**.

1. **Presentation tier: Angular SPA.** Standalone components in `web/src/app/pages`, a typed API client (`core/api.ts`), signal-based session state and route guards (`core/auth.ts`).
2. **Application tier: Spring Boot.** Each request passes through:
   * the **security filter chain** (CSRF check, session, `SessionUserFilter`, URL authorisation);
   * a **controller**;
   * a **transactional service**;
   * **Spring Data JPA repositories**.

   `GlobalExceptionHandler` converts every error into one JSON format.
3. **Data tier: PostgreSQL 16.** The schema is managed by Flyway and protected by constraints, indexes and triggers.

**Deployment.**
* Locally, `docker-compose.yml` runs PostgreSQL 16 and the application.
* For the hosted version, the Docker image runs on Render with a Render PostgreSQL database linked through `DATABASE_URL`.
* The Angular build is also served by Vercel, which forwards `/api/*` to Render, so the browser sees a single origin and the session cookie works.

| Package | Responsibility | Main classes |
|---|---|---|
| `security` | Filter chain, CSRF for the SPA, session principal | `SecurityConfig`, `SessionUserFilter`, `AppPrincipal` |
| `user` | Registration, login, profile, user administration, bootstrap admin | `AuthService`, `UserService`, `AdminBootstrap` |
| `ledger` | Accounts, journal posting, statements, deposits, integrity | `LedgerService`, `LedgerQueryService`, `DepositService` |
| `payment` | Payment lifecycle and search | `PaymentService` |
| `reconciliation` | CSV parsing, matching, review | `SettlementCsvParser`, `ReconciliationService` |
| `report` | Dashboards, reports, CSV | `ReportService`, `ReportController` |
| `event` | Transactional outbox, optional Kafka relay | `EventRecorder`, `OutboxRelay` |
| `common` | Error model, paging, money rules, CSV writer | `ApiException`, `GlobalExceptionHandler`, `Money`, `Csv` |
| `config` | Hosted database URL support | `DatabaseUrlEnvironmentPostProcessor` |

---

## 13. Data flow diagrams

Notation: a rectangle is an external entity, a circle is a process, a cylinder is a data store (D1–D7, named after the tables), and an arrow is a labelled data flow. Editable sources are in `documentation/diagrams/src/`.

### 13.1 DFD Level 0: context diagram

![Fig. 2: DFD Level 0](documentation/diagrams/svg/01-dfd-level0-context.svg)

*Fig. 2: DFD Level 0 (context diagram).* The whole system is one process. It exchanges data with two external entities, the customer and the administrator. The bank is shown as the source of the settlement file, which the administrator uploads; the system has no direct connection to a bank.

### 13.2 DFD Level 1

![Fig. 3: DFD Level 1](documentation/diagrams/svg/02-dfd-level1.svg)

*Fig. 3: DFD Level 1.* Seven processes:
* 1.0 Authenticate and manage users;
* 2.0 Record deposits;
* 3.0 Process payments;
* 4.0 Post journal entries;
* 5.0 Reconcile settlements;
* 6.0 Review exceptions;
* 7.0 Generate reports.

Processes 2.0, 3.0 and 5.0 never change balances directly. They pass balanced legs to process 4.0, which is the only process that writes to D2 (accounts) and D3 (journal).

### 13.3 DFD Level 2: payment processing (process 3.0)

![Fig. 4: DFD Level 2, payment processing](documentation/diagrams/svg/03-dfd-level2-payment.svg)

*Fig. 4: DFD Level 2 for process 3.0.*

### 13.4 DFD Level 2: reconciliation (process 5.0)

![Fig. 5: DFD Level 2, reconciliation](documentation/diagrams/svg/04-dfd-level2-reconciliation.svg)

*Fig. 5: DFD Level 2 for process 5.0.*

---

## 14. Entity-relationship diagram

![Fig. 6: ER diagram](documentation/diagrams/svg/05-er-diagram.svg)

*Fig. 6: Entity-relationship diagram (crow's-foot notation), generated from `V1__initial_schema.sql`.*

Main relationships:
* A user owns **zero or one** wallet account; the two system accounts have no owner.
* A user makes many payments, and an account has many journal lines.
* A journal entry has **two or more** lines; this minimum is enforced by a trigger.
* A reconciliation run has many records, and a record refers to at most one payment.

`journal_entries.source_id` refers to `deposits.id` for DEPOSIT entries and to `payments.id` for the other types. Because it points at two tables, it is a logical reference without a FOREIGN KEY constraint, protected by `UNIQUE (entry_type, source_id)`.

---

## 15. UML diagrams

### 15.1 Use case diagram

![Fig. 7: Use case diagram](documentation/diagrams/svg/06-use-case.svg)

*Fig. 7: Use case diagram.* *Create payment*, *Cancel payment*, *Record deposit* and *Upload settlement CSV* all «include» *Post journal entry*.

### 15.2 Class diagrams

![Fig. 8: Class diagram, domain model](documentation/diagrams/svg/07a-class-diagram-domain.svg)

*Fig. 8: Class diagram, domain model (JPA entities).*

![Fig. 9: Class diagram, service layer](documentation/diagrams/svg/07b-class-diagram-services.svg)

*Fig. 9: Class diagram, service layer.* `LedgerService` is the only class that changes balances; every other service depends on it.

### 15.3 Sequence diagram: payment processing

![Fig. 10: Sequence diagram, payment](documentation/diagrams/svg/08-sequence-payment.svg)

*Fig. 10: Sequence diagram for `POST /api/payments`.*

### 15.4 Sequence diagram: CSV reconciliation

![Fig. 11: Sequence diagram, reconciliation](documentation/diagrams/svg/09-sequence-reconciliation.svg)

*Fig. 11: Sequence diagram for `POST /api/admin/reconciliation/runs`.*

### 15.5 Activity diagram: payment processing

![Fig. 12: Activity diagram, payment](documentation/diagrams/svg/10-activity-payment.svg)

*Fig. 12: Activity diagram, payment processing and cancellation.*

### 15.6 Activity diagram: reconciliation

![Fig. 13: Activity diagram, reconciliation](documentation/diagrams/svg/11-activity-reconciliation.svg)

*Fig. 13: Activity diagram, reconciliation and exception review.*

### 15.7 State diagram: payment lifecycle

![Fig. 14: State diagram, payment](documentation/diagrams/svg/12-state-payment.svg)

*Fig. 14: Payment states and the ledger postings on each transition.*

---

## 16. Database design and data dictionary

The complete data dictionary (every column, type, default and constraint) is in **`documentation/database/DATABASE_DESIGN.md`**. This section summarises it.

### 16.1 Tables

| Table | Purpose | Key constraints |
|---|---|---|
| `users` | Customers and administrators | `email` unique and lower case; `role` ∈ {USER, ADMIN}; BCrypt `password_hash`; lockout fields |
| `accounts` | Chart of accounts: SYS-BANK, SYS-CLEARING, one WALLET per customer | `code` unique; `owner_id` unique FK; `type` ∈ {ASSET, LIABILITY}; `balance ≥ 0` |
| `deposits` | Admin deposits | `reference` unique; `(created_by, idempotency_key)` unique; `amount > 0` |
| `payments` | Customer payments | `reference` unique; `(user_id, idempotency_key)` unique; status check; settled ⇒ settled amount and time |
| `journal_entries` | Posting header | `(entry_type, source_id)` unique; append-only |
| `journal_lines` | Debits and credits | `direction` check; `amount > 0`; `balance_after ≥ 0`; deferred balancing trigger; append-only |
| `reconciliation_runs` | One row per processed file | SHA-256 `file_hash` (indexed); `reprocess_of` self-FK; outcome counters |
| `reconciliation_records` | One row per CSV row and per missing payment | outcome and review-status checks; optional FK to payment |
| `outbox_events` | Integration events | `event_id` PK (`reference:type`); partial index on pending events |

### 16.2 Integrity rules enforced by PostgreSQL

| Rule | Mechanism |
|---|---|
| Every entry balances (≥ 2 lines, Σ debit = Σ credit) | `CONSTRAINT TRIGGER trg_journal_entry_balanced … DEFERRABLE INITIALLY DEFERRED` |
| Journal cannot be changed | `BEFORE UPDATE OR DELETE` triggers raising an exception |
| No negative balance | `CHECK (balance >= 0)` on accounts and on `balance_after` |
| One posting per document and type | `UNIQUE (entry_type, source_id)` |
| No duplicate payment per request | `UNIQUE (user_id, idempotency_key)` |
| Valid enumerations | `CHECK (… IN (…))` on role, type, status, direction, outcome, review status |

### 16.3 Normalisation

The tables are in **third normal form**. There are two deliberate, controlled redundancies:
* `accounts.balance` is kept for fast reads and as a single row to lock. It can always be recomputed from `journal_lines`, and the integrity check proves it equals the journal.
* `journal_lines.balance_after` is a snapshot for statements.

### 16.4 Migrations

Flyway applies `src/main/resources/db/migration/V1__initial_schema.sql` at startup and records it with a checksum in `flyway_schema_history`. Hibernate runs with `ddl-auto=validate`: it never changes the schema. Future changes are new versioned files (`V2__…`).

---

## 17. Module descriptions

| Module | Users | Functions | Main API |
|---|---|---|---|
| **Authentication and profile** | All | Register (opens a wallet), sign in (session rotation, lockout), sign out, profile, password change | `/api/auth/*`, `/api/profile*` |
| **User administration** | Admin | Search users by name/email, role and status; enable/disable; change role; unlock; self-lockout guard | `/api/admin/users` |
| **Ledger** | All / Admin | Wallet balance and statement; chart of accounts; journal; integrity check | `/api/ledger/*`, `/api/admin/ledger/*` |
| **Deposits** | Admin | Credit a customer wallet (idempotent) | `POST /api/admin/deposits` |
| **Payments** | Customer / Admin | Create (idempotent, balance-checked), search/filter/sort/page, detail with postings and reconciliation history, cancel | `/api/payments*`, `/api/admin/payments` |
| **Reconciliation** | Admin | Upload and validate CSV, classify rows, settle matches, detect duplicates, reprocess, list runs and records, resolve exceptions, CSV template | `/api/admin/reconciliation/*` |
| **Reports and dashboards** | All / Admin | Customer dashboard; admin statistics; payment, balance and reconciliation reports; CSV exports of payments, statement and journal | `/api/dashboard`, `/api/reports/*`, `/api/admin/stats`, `/api/admin/reports/*` |
| **Events** | System | Record events in the outbox; optional relay to Kafka | — |

---

## 18. Algorithms and workflow explanations

### 18.1 Posting a journal entry (`LedgerService.post`)

```
post(type, sourceId, reference, description, actor, legs):
  1. require ≥ 2 legs, every amount > 0, Σ debit legs = Σ credit legs    → else error
  2. lock every affected account: SELECT … FOR UPDATE, in ascending id order
  3. if an entry (type, sourceId) already exists → 409 DUPLICATE_POSTING
  4. for each leg:
        effect = +amount if (account is ASSET and leg is DEBIT) or (LIABILITY and CREDIT) else −amount
        newBalance = balance + effect;  if newBalance < 0 → 422 INSUFFICIENT_FUNDS (whole transaction rolls back)
        add line(account, direction, amount, balance_after = newBalance)
  5. insert entry and lines
  6. at COMMIT, PostgreSQL's deferred trigger re-checks Σ debit = Σ credit for the entry
```

Ordered locking (step 2) prevents deadlock: every transaction acquires locks in the same global order, so a cycle of waiting transactions cannot form.

### 18.2 Idempotent payment creation (`PaymentService.create`)

```
create(user, key, request):
  lock(wallet, SYS-CLEARING)
  existing = find payment by (user, key)
  if existing: return existing if details equal, else 409 IDEMPOTENCY_CONFLICT
  reference = 'PAY-' + nextval(payment_reference_seq)
  if wallet.balance < amount: save FAILED('Insufficient funds'); record PAYMENT_FAILED; return (HTTP 422)
  save PROCESSING; post(PAYMENT, Dr wallet amount, Cr SYS-CLEARING amount); record PAYMENT_CREATED
```

A concurrent duplicate waits at the lock and then finds the committed payment. The unique constraint `(user_id, idempotency_key)` is the final safeguard.

### 18.3 Cancellation (`PaymentService.cancel`)

The method locks the accounts and the payment row and requires status PROCESSING (otherwise 409 INVALID_PAYMENT_STATE). It then sets CANCELLED and posts PAYMENT_REVERSAL: Dr SYS-CLEARING, Cr wallet. The unique posting key makes a second reversal impossible.

### 18.4 Reconciliation (`ReconciliationService.process`)

```
process(admin, file, reprocess):
  hash = SHA-256(file)
  if a run with this hash exists and not reprocess → 409 DUPLICATE_FILE (runId)
  rows = SettlementCsvParser.parse(file)            -- file-level errors → 400, nothing saved
  lock(SYS-CLEARING, SYS-BANK); create run; seen = {}
  for each row:
     invalid → INVALID_ROW
     reference in seen → DUPLICATE_IN_FILE
     payment = lock payment by reference;  none → NOT_FOUND
     PROCESSING and amount equal → settle (Dr SYS-CLEARING, Cr SYS-BANK) → MATCHED
     PROCESSING and amount differs → AMOUNT_MISMATCH
     SETTLED and same settled amount → ALREADY_SETTLED (nothing posted)
     otherwise (SETTLED at other amount, CANCELLED, FAILED) → INVALID_STATE
  for each PROCESSING payment created before the run and not in seen → MISSING_IN_FILE
  save counters and records   -- all in one transaction
```

Matched and already-settled records need no review. Every other outcome is stored with review status OPEN.

### 18.5 CSV validation (`SettlementCsvParser`)

| Level | Rule | Error |
|---|---|---|
| File | Not empty; text, not binary | `EMPTY_FILE`, `INVALID_FILE` |
| File | Strict UTF-8 (BOM removed) | `INVALID_ENCODING` |
| File | Header `reference,amount[,settlement_date]` (case-insensitive) | `INVALID_HEADER` |
| File | 1 – 10,000 data rows; at most 1 MB | `NO_ROWS`, `TOO_MANY_ROWS`, upload limit |
| Row | Correct number of columns; line ≤ 300 characters | `INVALID_ROW` |
| Row | Reference `[A-Z0-9-]{1,30}` after upper-casing | `INVALID_ROW` |
| Row | Amount positive, ≤ 2 decimals, ≤ ₹1,00,00,000 | `INVALID_ROW` |
| Row | Date ISO `YYYY-MM-DD`, not in the future (IST) | `INVALID_ROW` |

### 18.6 Integrity check (`LedgerQueryService.integrity`)

The check computes Σ debits and Σ credits over all lines and lists unbalanced entries. For each account it recomputes the balance from the journal (ASSET: Dr − Cr; LIABILITY: Cr − Dr) and compares it with the stored balance. Finally it checks that total assets equal total liabilities. The ledger is *consistent* only if all four conditions hold.

---

## 19. Implementation details

### 19.1 Security implementation

* **Passwords:** BCrypt (`BCryptPasswordEncoder`). Login spends equal BCrypt time when the email is unknown and returns the same message, so registered emails cannot be discovered.
* **Sessions:** HttpOnly `JSESSIONID` cookie, SameSite=Lax, Secure in production. The session id is rotated at login (`changeSessionId`), and logout invalidates the session.
* **CSRF:** `CookieCsrfTokenRepository` with a readable `XSRF-TOKEN` cookie; Angular echoes it in `X-XSRF-TOKEN`.
* **Authorisation:**
  * URL rules: `/api/admin/**` requires ADMIN, other `/api/**` requires sign-in.
  * Ownership checks return 404 for other users' payments.
  * `SessionUserFilter` reloads the user on each request, so disabling or demoting someone is immediate.
* **Errors and logging:** the uniform error JSON never contains stack traces (`server.error.include-*=never`). Logs contain ids and references, never passwords.
* **Headers:** Content-Security-Policy (`default-src 'self'`, `frame-ancestors 'none'`), `X-Content-Type-Options: nosniff`, Referrer-Policy.
* **CSV exports:** every cell is quoted, and formula-like values are prefixed with `'`.
* **Secrets:** read only from environment variables. The first administrator is created from `FINLEDGER_ADMIN_*` by `AdminBootstrap`.

### 19.2 Frontend implementation

* **Routing:**
  * guest routes: `/login`, `/register`;
  * customer routes: `/dashboard`, `/payments`, `/payments/:id`, `/ledger`, `/reports`, `/profile`;
  * admin routes: `/admin`, `/admin/users`, `/admin/payments`, `/admin/ledger`, `/reconciliation`, `/reconciliation/:id`.
* **Guards and states:** routes are protected by guards. Every page has loading, empty and error states with a *Retry* button.
* **Idempotency:** the New payment panel creates a fresh UUID Idempotency-Key each time it opens and reuses it on retry.
* **Validation:** forms check required fields, email format, the password rule, the amount range and decimals, and display server field errors.
* **Responsive design:** CSS breakpoints at 1080, 900 and 650 px.

### 19.3 Configuration and deployment

* **Configuration:** `application.properties` reads all settings from environment variables. `DATABASE_URL` is also accepted, converted by `DatabaseUrlEnvironmentPostProcessor`.
* **Docker:** `Dockerfile` has three stages (Node build of Angular → Maven build of the jar → JRE 21 runtime as a non-root user). `docker-compose.yml` starts PostgreSQL 16 and the app on port 8081.
* **Render:** `render.yaml` describes the web service and the free PostgreSQL database.
* **Vercel:** `web/vercel.json` builds the frontend, rewrites `/api/*` to Render, and skips the build when `web/` is unchanged.

---

## 20. Testing methodology

| Level | What | Tools |
|---|---|---|
| Unit tests | CSV parsing rules, CSV export escaping, database-URL conversion, debit/credit effect | JUnit 5, AssertJ |
| Integration tests (main suite) | Every API flow through real security filters, services and a **real PostgreSQL 16** with the production Flyway migration | Spring Boot Test, MockMvc, Testcontainers |
| HTTP end-to-end test | Cookie session and CSRF exactly as a browser does | `BrowserSessionFlowTest` (embedded server, `java.net.http` client) |
| Concurrency tests | 40 parallel retries with one key; 8 parallel overdrawing payments | `ExecutorService` threads against PostgreSQL |
| Database attack tests | Raw SQL trying to unbalance, modify or overdraw the ledger | `JdbcTemplate` |
| Optional relay test | Outbox → Kafka, dead-letter topic, Redis lease | `OutboxRelayIT` (`mvn verify`) |
| Manual system testing | Full user journeys in the browser, results confirmed with SQL | Docker Compose stack |
| Deployment checks | Live site responses, security headers, CSRF through the Vercel proxy | `curl` |

**Black-box** techniques (equivalence classes, boundary values such as 10,000 vs 10,001 rows and ₹0.01 minimum) are applied in the validation tests. **White-box** coverage of each reconciliation outcome branch is achieved by `ReconciliationTest.matchesMismatchesAndReportsMissingRecords`.

---

## 21. Test cases and results

The full table of **75 test cases** (ID, module, scenario, preconditions, input, expected result, actual result, status, evidence) is in **`documentation/test-cases/TEST_CASES.md`**, with a CSV copy. Representative cases:

| ID | Scenario | Expected result | Status |
|---|---|---|---|
| TC-AUTH-06 | Five wrong passwords, then the correct one | 401 ×5, then 401 ACCOUNT_LOCKED | Pass |
| TC-AUTHZ-04 | Customer opens another customer's payment | 404 | Pass |
| TC-LED-06 | Unbalanced entry inserted directly with SQL | COMMIT fails: "is unbalanced" | Pass |
| TC-LED-07 | UPDATE/DELETE on the journal | Rejected: append-only | Pass |
| TC-PAY-04 | Payment above balance | FAILED, no posting, HTTP 422 | Pass |
| TC-PAY-10 | 8 parallel ₹60 lakh payments on ₹1 crore | Exactly 1 succeeds | Pass |
| TC-DUP-03 | 40 parallel requests with one key | 1 payment, 2 lines, 1 event | Pass |
| TC-CAN-01 | Cancel twice | Reversed once; second 409 | Pass |
| TC-REC-03 | Same file again; then reprocess | 409 DUPLICATE_FILE; ALREADY_SETTLED, one settlement | Pass |
| TC-MIS-01 | Mismatch, then corrected file | AMOUNT_MISMATCH, then MATCHED once | Pass |
| TC-CSV-01 | Empty / wrong header / non-UTF-8 / 10,001 rows | Specific 400 codes | Pass |

**Execution summary (evidence, not estimates):**

| Run | Date | Result |
|---|---|---|
| `mvn test`: 56 tests in 11 classes, PostgreSQL 16 via Testcontainers | 29-12-2026 | **56 passed, 0 failed, 0 errors** |
| `mvn verify`: adds `OutboxRelayIT` (Kafka, Redis) | 27-12-2026 | **1 passed** |
| Manual walkthrough, Docker Compose (14 cases) | 27-12-2026 | All as expected; one UI defect found and fixed (file input overlapping the *Reconcile* button) |
| Deployment checks on the live site (4 cases) | 28-12-2026 | All as expected |
| Not yet executed or incomplete | — | 4 manual cases: TC-AUTHZ-06, TC-USER-05, TC-CAN-03 not executed; TC-ERR-03 partly executed |

---

## 22. Screenshots

*Insert screenshots captured from your running application here, using the numbers and captions in `documentation/screenshots/SCREENSHOT_CHECKLIST.md`. No screenshots are included yet, and none should be invented.*

| No. | Screen | Caption |
|---|---|---|
| 22.1 | Sign-in page | Fig. 22.1: Sign-in page |
| 22.2 | Registration with validation | Fig. 22.2: Registration form with password validation |
| 22.4 | Customer dashboard | Fig. 22.4: New customer dashboard (empty wallet) |
| 22.5 | Admin overview | Fig. 22.5: Administrator operations overview |
| 22.6 | User management | Fig. 22.6: User management |
| 22.8 | Payment creation | Fig. 22.8: Payment creation |
| 22.10 | Payment history | Fig. 22.10: Payment history and filters |
| 22.11 | Payment detail with postings | Fig. 22.11: Payment detail with its double-entry postings |
| 22.13 | Wallet statement | Fig. 22.13: Customer wallet statement |
| 22.14 | Account balances | Fig. 22.14: Chart of accounts and balances |
| 22.16 | CSV upload | Fig. 22.16: Settlement file upload |
| 22.17 | Reconciliation results | Fig. 22.17: Reconciliation results |
| 22.18 | Mismatch details | Fig. 22.18: Amount mismatch flagged for review |
| 22.20 | Duplicate-file warning | Fig. 22.20: Duplicate settlement file detection |
| 22.23 | Reports | Fig. 22.23: Reports with date filter |
| 22.24 | CSV export | Fig. 22.24: CSV export |
| 22.25 | Mobile layout | Fig. 22.25: Responsive mobile layout |

(The checklist has 29 entries, including optional ones.)

---

## 23. Results and discussion

### 23.1 Results

1. **All objectives were implemented.** Each of the eight objectives in §3 maps to working code and to passing tests (§21).
2. **The ledger stays consistent under all tested conditions.** After the manual walkthrough (one deposit of ₹50,000, payments of ₹2,500.00 and ₹780.50, one settlement), the database showed:
   * Σ debit = Σ credit = **₹55,780.50**;
   * SYS-BANK **₹47,500.00** = SYS-CLEARING **₹780.50** + wallet **₹46,719.50**.
3. **Duplicates and overdrafts were prevented under concurrency.** 40 parallel identical requests produced one payment; 8 parallel payments that would together overdraw produced exactly one success.
4. **Reconciliation identified every discrepancy class.** A file with a correct row, a ₹0.50 short payment, an unknown reference and a malformed line produced exactly one MATCHED, one AMOUNT_MISMATCH, one NOT_FOUND and one INVALID_ROW. Re-uploading the file was refused, and reprocessing created no second settlement.
5. **The database rules hold even when the application is bypassed.** Tests that write directly with SQL could not create an unbalanced entry, edit the journal or make a balance negative.

### 23.2 Discussion

* **Defence in depth.** Placing the balancing rule in the database as well as in Java costs one trigger, and it means a future bug, a manual SQL fix or a retried request cannot corrupt the books. This was the most important design decision of the project.
* **Pessimistic vs optimistic concurrency.** Locking balance rows makes concurrent payments wait rather than fail. For short, contended updates this is simpler and safer than retry loops; ordered locking removes the deadlock risk.
* **Testing on the real database.** Using Testcontainers instead of an in-memory database was essential: H2 cannot run the PL/pgSQL triggers, so tests on H2 would not have proved the most important guarantees.
* **Performance was not measured** for this version, so no throughput or latency figures are claimed.

---

## 24. Limitations

1. Sessions are held in application memory: a restart signs all users out, and only one instance can run.
2. There is no email verification, password reset or two-factor authentication.
3. There is no real bank or payment-gateway integration; settlement files are uploaded manually in a fixed CSV format.
4. Settlement files are processed synchronously, up to 10,000 rows and 1 MB.
5. Single currency (INR) only.
6. The free hosting tier sleeps when idle, so the first request can take about a minute. The free Render database expires on 27-01-2027 unless upgraded.
7. No performance or load testing was carried out for this version.

---

## 25. Conclusion

FinLedger meets the objectives set out in the synopsis:

* It records money with genuine double-entry bookkeeping, and the ledger is protected twice: by the application and by PostgreSQL triggers and constraints.
* Payments are idempotent and safe under concurrency.
* Settlement files are reconciled automatically, with mismatches, unknown references, duplicates and missing settlements identified. Reprocessing never duplicates a ledger entry.
* Role-based security, a responsive interface, reports and CSV exports make it usable by both customers and an operations team.

The most important lesson of the project is that **financial correctness must not depend on the application alone**. Locks, unique keys, check constraints and a deferred balancing trigger in the database guarantee consistency even if a bug, a retry or a concurrent request slips past the Java code, and the test suite demonstrates this by attacking the database directly.

---

## 26. Future scope

* Integration with a real payment gateway or bank API (webhooks instead of manual CSV upload).
* Multi-currency wallets with exchange-rate accounts.
* Email verification, password reset and two-factor authentication.
* Scheduled, asynchronous reconciliation of very large files with progress reporting.
* Maker–checker (four-eyes) approval for deposits and large payments.
* Persistent sessions (Spring Session JDBC) and horizontal scaling.
* Charts on the dashboard and PDF statements.
* An audit-log viewer for administrative actions.
* Load testing and performance tuning.

---

## 27. Bibliography

1. Pacioli, L. (1494). *Summa de arithmetica, geometria, proportioni et proportionalità*. Venice: Paganino de Paganini.
2. Fowler, M. (1996). *Analysis Patterns: Reusable Object Models*. Addison-Wesley.
3. Fowler, M. (2002). *Patterns of Enterprise Application Architecture*. Addison-Wesley.
4. Gray, J., & Reuter, A. (1993). *Transaction Processing: Concepts and Techniques*. Morgan Kaufmann.
5. Kleppmann, M. (2017). *Designing Data-Intensive Applications*. O'Reilly Media.
6. Richardson, C. (2018). *Microservices Patterns*. Manning.
7. Fielding, R. T. (2000). *Architectural Styles and the Design of Network-based Software Architectures* (Doctoral dissertation). University of California, Irvine.
8. Provos, N., & Mazières, D. (1999). A Future-Adaptable Password Scheme. *Proceedings of the 1999 USENIX Annual Technical Conference*.
9. Silberschatz, A., Korth, H. F., & Sudarshan, S. (2019). *Database System Concepts* (7th ed.). McGraw-Hill.
10. Walls, C. (2022). *Spring in Action* (6th ed.). Manning.
11. Leach, B. (2017). Designing robust and predictable APIs with idempotency. Stripe Blog. https://stripe.com/blog/idempotency
12. IETF HTTPAPI Working Group. *The Idempotency-Key HTTP Header Field* (Internet-Draft). https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/
13. Spring Boot Reference Documentation. https://docs.spring.io/spring-boot/
14. Spring Security Reference. https://docs.spring.io/spring-security/reference/
15. PostgreSQL 16 Documentation. https://www.postgresql.org/docs/16/
16. Flyway Documentation. https://documentation.red-gate.com/flyway
17. Angular Documentation. https://angular.dev/
18. OWASP Cheat Sheet Series. https://cheatsheetseries.owasp.org/
19. Testcontainers for Java. https://java.testcontainers.org/
