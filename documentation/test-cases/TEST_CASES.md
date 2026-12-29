# FinLedger — Test case document

*BSc Computer Science (SPPU), Semester VI major project. Prepared from the test code in `src/test/java/com/finledger` and from recorded manual checks.*

## 1. How to read this document

* **Actual Result / Status** are filled in **only where there is real execution evidence**. The *Evidence* column names the source:
  * *Automated*: the named JUnit test method. All 56 tests in `mvn test` passed on **29-12-2026** (11 test classes, 0 failures, 0 errors). Tests run against a real PostgreSQL 16 database started by Testcontainers.
  * *Manual walkthrough*: performed by the developer in a browser on the local Docker Compose stack on **27-12-2026**. Results were confirmed afterwards with SQL.
  * *Deployment check*: requests made with `curl` to the live Render/Vercel deployment on **28-12-2026**.
* Rows with an **empty Actual Result and Status have not been executed yet.** Run them before submission and fill them in by hand.
* Totals: **75 test cases**, **71 with Pass evidence**, **4 still to execute or complete**. No case has failed.

To re-run the automated tests (requires Docker):

```bash
mvn test          # 56 tests on PostgreSQL 16
mvn verify        # also runs OutboxRelayIT with Kafka and Redis
```

## 2. Summary by module

| Module | Cases | Pass | Not yet executed |
|---|---|---|---|
| Authentication | 11 | 11 | 0 |
| Authorization | 6 | 5 | 1 |
| User management | 5 | 4 | 1 |
| Double-entry ledger | 10 | 10 | 0 |
| Payment processing | 10 | 10 | 0 |
| Duplicate payment prevention | 3 | 3 | 0 |
| Payment cancellation | 3 | 2 | 1 |
| CSV reconciliation | 7 | 7 | 0 |
| Invalid CSV files | 4 | 4 | 0 |
| Mismatched settlement amounts | 2 | 2 | 0 |
| Reports and exports | 7 | 7 | 0 |
| Database operations | 3 | 3 | 0 |
| Error handling | 4 | 3 | 1 |
| **Total** | **75** | **71** | **4** |

## 3. Authentication

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-AUTH-01 | Authentication | Register a new customer | No account with the email exists | Full name, email, valid password (letter + digit, 8-72 chars) | 201 Created; user stored with a BCrypt hash, not the password; wallet WALLET-n opened with balance ₹0.00 | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.registerCreatesUserWithHashedPasswordAndWallet |
| TC-AUTH-02 | Authentication | Register with an email already in use | Account with the email exists | Same email again | 409 EMAIL_TAKEN; no second user | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.duplicateEmailAndWeakPasswordAreRejected |
| TC-AUTH-03 | Authentication | Register with a weak password | None | Password 'short' | 400 VALIDATION_FAILED with a message on the password field | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.duplicateEmailAndWeakPasswordAreRejected |
| TC-AUTH-04 | Authentication | Weak password is flagged in the browser before submission | Registration page open | Password 'short' | Form shows '8–72 characters with at least one letter and one digit.' | As expected. Message shown under the password field (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /register |
| TC-AUTH-05 | Authentication | Sign in, use a protected endpoint, sign out | Registered user | Correct email and password; then POST /api/auth/logout | Login 200; GET /api/auth/me 200; logout 204; GET /api/auth/me afterwards 401 | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.loginSessionAndLogout |
| TC-AUTH-06 | Authentication | Wrong password and account lockout | Registered user | Wrong password 5 times, then the correct password | 401 INVALID_CREDENTIALS five times, then 401 ACCOUNT_LOCKED (15 minutes) | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.wrongPasswordIsRejectedAndFiveFailuresLockTheAccount |
| TC-AUTH-07 | Authentication | Unknown email does not reveal that the account is missing | None | Unregistered email | Same 401 INVALID_CREDENTIALS message as a wrong password | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.unknownEmailGivesTheSameErrorAsAWrongPassword |
| TC-AUTH-08 | Authentication | CSRF protection | Signed in | POST without the X-XSRF-TOKEN header | 403 Forbidden | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.stateChangingRequestsNeedACsrfToken; BrowserSessionFlowTest |
| TC-AUTH-09 | Authentication | Real browser-style session over HTTP | Embedded server running | GET /api/auth/csrf; register with and without the token | 403 without header, 201 with header; JSESSIONID cookie is HttpOnly | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | BrowserSessionFlowTest.registerUseSessionAndLogout |
| TC-AUTH-10 | Authentication | Edit profile and change password | Signed in | New full name; current + new password | Name updated; old password stops working, new one works | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthenticationTest.profileUpdateAndPasswordChange |
| TC-AUTH-11 | Authentication | Sign in to the hosted site with a wrong password | Live site https://finledger-sb24.vercel.app | Unknown email + wrong password | 401 INVALID_CREDENTIALS 'Incorrect email or password' | As expected. Checked with curl through Vercel on 28-12-2026 | Pass | Manual (deployment check) |

## 4. Authorization

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-AUTHZ-01 | Authorization | Customer cannot use admin endpoints | Signed in as USER | GET /api/admin/stats, /users, /payments; POST deposit; upload settlement file | 403 Forbidden for each | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthorizationTest.regularUsersCannotReachAdminEndpoints |
| TC-AUTHZ-02 | Authorization | Administrator can use admin endpoints | Signed in as ADMIN | Same requests | 200 OK | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthorizationTest.adminsCanReachAdminEndpoints |
| TC-AUTHZ-03 | Authorization | Anonymous access to protected data | Not signed in | GET /api/auth/me, /api/payments, /api/admin/stats | 401 Unauthorized | As expected. Checked with curl on the live Render service, 28-12-2026 | Pass | Manual (deployment check) |
| TC-AUTHZ-04 | Authorization | Customer cannot see or cancel another customer's payment | Two customers; payment owned by B | A requests GET and POST cancel on B's payment | 404 Not Found (existence not revealed) | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthorizationTest.usersCannotSeeOrCancelOtherUsersPayments |
| TC-AUTHZ-05 | Authorization | Angular route guard redirects anonymous users | Not signed in | Open /dashboard | Redirect to /login?returnUrl=%2Fdashboard | As expected. Redirected to the sign-in page (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /dashboard |
| TC-AUTHZ-06 | Authorization | Customer opens an admin page in the browser | Signed in as USER | Open /admin | Redirected away from the admin page |   |   | Manual: not yet executed |

## 5. User management

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-USER-01 | User management | Disabling a user ends their session immediately | User signed in | Admin sets enabled=false | User's next request returns 401 | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthorizationTest.disablingAUserEndsTheirSessionImmediately |
| TC-USER-02 | User management | Promotion takes effect without signing in again | User signed in | Admin sets role=ADMIN | Next request can reach admin endpoints | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthorizationTest.promotionTakesEffectWithoutLoggingInAgain |
| TC-USER-03 | User management | Admin cannot disable or demote themselves | Signed in as ADMIN | PATCH own account enabled=false / role=USER | 409 SELF_LOCKOUT | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | AuthorizationTest.adminsCannotDisableOrDemoteThemselves |
| TC-USER-04 | User management | User list in the admin UI | Admin signed in; one customer registered | Open Users page | Both users listed with role, wallet balance and status | As expected. Asha Rao (User, WALLET-2) and Administrator (Admin) listed (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /admin/users |
| TC-USER-05 | User management | Unlock a locked account from the UI | Customer locked after 5 failures | Admin clicks Unlock | Customer can sign in again |   |   | Manual: not yet executed |

## 6. Double-entry ledger

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-LED-01 | Double-entry ledger | Deposit posts Dr bank / Cr wallet | Customer with wallet | Admin deposits ₹100 | Entry DEPOSIT with Dr SYS-BANK 100 and Cr WALLET 100; wallet balance 100 | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.depositDebitsBankAndCreditsWallet |
| TC-LED-02 | Double-entry ledger | Deposit replay with the same key | Deposit made with key K | Same deposit with key K | Same deposit returned; balance not doubled | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.depositIsIdempotent |
| TC-LED-03 | Double-entry ledger | Deposit from the admin UI | Admin on Users page | Deposit ₹50,000 to WALLET-2 | Notice 'DEP-100001: deposited to WALLET-2. New balance ₹50,000.00' | As expected. Notice shown; wallet column updated to ₹50,000.00 (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /admin/users |
| TC-LED-04 | Double-entry ledger | Payment posts Dr wallet / Cr clearing | Funded wallet | Create payment | Two lines with equal amounts: Dr WALLET, Cr SYS-CLEARING | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.paymentDebitsWalletAndCreditsClearingWithEqualTotals |
| TC-LED-05 | Double-entry ledger | Integrity check | Ledger with postings | GET /api/admin/ledger/integrity | consistent=true; debits = credits; assets = liabilities; no mismatches | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.integrityCheckFindsTheLedgerConsistent |
| TC-LED-06 | Double-entry ledger | Database rejects an unbalanced entry | None | Insert an entry with one 10.00 debit line via SQL | COMMIT fails: 'Journal entry … is unbalanced'; nothing saved | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.databaseRejectsAnUnbalancedJournalEntry |
| TC-LED-07 | Double-entry ledger | Journal is append-only | Existing entry | UPDATE and DELETE on journal_entries / journal_lines via SQL | Rejected: 'The ledger is append-only' | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.journalIsAppendOnly |
| TC-LED-08 | Double-entry ledger | Database rejects negative balances | Account with balance | UPDATE accounts SET balance = -1 | Rejected by ck_accounts_balance_non_negative | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.databaseRejectsNegativeBalances |
| TC-LED-09 | Double-entry ledger | Debit/credit effect follows account type | None | ASSET and LIABILITY accounts with DEBIT and CREDIT | ASSET +debit/−credit; LIABILITY +credit/−debit | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | LedgerTest.directionEffectFollowsAccountType |
| TC-LED-10 | Double-entry ledger | Books balance after a full workflow | Walkthrough completed | SQL totals on journal_lines and accounts | Σ debit = Σ credit = ₹55,780.50; SYS-BANK 47,500.00 = clearing 780.50 + wallet 46,719.50 | As expected. Values exactly as expected (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: psql query |

## 7. Payment processing

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-PAY-01 | Payment processing | Create a payment over HTTP | Wallet funded | Payee, account, amount, Idempotency-Key | 201 Created, status PROCESSING, reference PAY-…; wallet reduced | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.createPaymentOverHttp |
| TC-PAY-02 | Payment processing | Create a payment from the UI | Customer with ₹50,000 | Atlas Logistics, HDFC0001234567, ₹2,500 | Notice 'PAY-100001 created · processing · awaiting bank settlement' | As expected. Notice shown; payment listed as Processing (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /payments |
| TC-PAY-03 | Payment processing | Invalid input is rejected with field messages | Signed in | Blank payee, bad account, zero amount; missing header | 400 with fields.payeeName, payeeAccount, amount; 'Missing required header Idempotency-Key' | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.invalidInputIsRejectedWithFieldMessages |
| TC-PAY-04 | Payment processing | Insufficient balance | Wallet ₹100 | Payment ₹500 | 422; payment stored as FAILED 'Insufficient funds'; no journal posting; balance unchanged | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.insufficientBalanceIsRecordedAsFailedWithoutPosting |
| TC-PAY-05 | Payment processing | UI warns before an over-balance payment | Available ₹46,719.50 | Amount ₹60,000 | Field message 'This is more than your available balance.' | As expected. Warning shown under the amount field (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /payments |
| TC-PAY-06 | Payment processing | Search, filter and sort | Three payments, one cancelled | status, minAmount, from/to, sort=amount; reversed date range | Correct counts (3 / 1 / 1 / 0); ascending sort; from > to gives 400 | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.searchFiltersByStatusAmountAndDate |
| TC-PAY-07 | Payment processing | Payment detail shows ledger postings | Payment exists | GET /api/payments/{id} | Detail includes the PAYMENT entry with Dr WALLET and Cr SYS-CLEARING | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.paymentDetailShowsItsLedgerEntries |
| TC-PAY-08 | Payment processing | Payment detail page in the UI | PAY-100001 exists | Open /payments/1 | Shows payee, amount, status and two ledger lines (WALLET-2 debit, SYS-CLEARING credit) | As expected. Both lines of ₹2,500.00 shown (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /payments/1 |
| TC-PAY-09 | Payment processing | Rollback leaves no trace | Funded wallet | Create payment in a transaction marked rollback-only | No payment, no journal entry, balance unchanged | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.rolledBackTransactionLeavesNoTrace |
| TC-PAY-10 | Payment processing | Concurrent payments cannot overdraw | Wallet ₹1,00,00,000 | 8 parallel payments of ₹60,00,000 | Exactly 1 succeeds; balance ₹40,00,000; none negative | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.concurrentPaymentsCannotOverdraw |

## 8. Duplicate payment prevention

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-DUP-01 | Duplicate payment prevention | Replay with the same Idempotency-Key | Payment created with key K | Same request with key K | Same payment returned (Idempotent-Replayed: true); still only 2 journal lines | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.replayWithTheSameKeyReturnsTheSamePaymentAndPostsOnce |
| TC-DUP-02 | Duplicate payment prevention | Same key, different details | Payment created with key K | Key K with a different amount | 409 IDEMPOTENCY_CONFLICT | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.sameKeyWithDifferentDetailsIsAConflict |
| TC-DUP-03 | Duplicate payment prevention | 40 concurrent retries with one key | Funded wallet | 40 parallel identical requests | Exactly 1 payment, 2 journal lines, 1 outbox event | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.concurrentRetriesCreateExactlyOnePayment |

## 9. Payment cancellation

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-CAN-01 | Payment cancellation | Cancel a processing payment, then again | Payment PROCESSING | POST /cancel twice | First: CANCELLED, funds returned, PAYMENT_REVERSAL posted (4 lines in total). Second: 409, still 4 lines | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | PaymentTest.cancelReversesThePaymentOnceOnly |
| TC-CAN-02 | Payment cancellation | A settled payment cannot be cancelled | Payment settled by reconciliation | POST /cancel | 409 INVALID_PAYMENT_STATE | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.settledPaymentCannotBeCancelled |
| TC-CAN-03 | Payment cancellation | Cancel from the payment detail page | Payment PROCESSING | Click Cancel payment | Status Cancelled; wallet balance restored; reversal entry shown |   |   | Manual: not yet executed |

## 10. CSV reconciliation

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-REC-01 | CSV reconciliation | Mixed settlement file | Payments in several states | File with matched, mismatched, unknown, duplicate, invalid and cancelled rows | Each outcome counted; only the matching payment settled; bank reduced by its amount; unsent payment reported MISSING_IN_FILE | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.matchesMismatchesAndReportsMissingRecords |
| TC-REC-02 | CSV reconciliation | Upload from the UI | PAY-100001 ₹2,500 and PAY-100002 ₹780.50 processing | CSV: PAY-100001,2500.00 · PAY-100002,780.00 · PAY-999999,10.00 · 'bad row,abc' | 1 matched, 1 amount mismatch, 1 not found, 1 invalid row | As expected. Run #1 showed exactly these counters (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /reconciliation |
| TC-REC-03 | CSV reconciliation | Duplicate file is refused; reprocessing never posts twice | Run #1 processed | Same file; then with reprocess=true | 409 DUPLICATE_FILE with runId; reprocess gives ALREADY_SETTLED and still one SETTLEMENT entry | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.duplicateFileIsRefusedAndReprocessingNeverPostsTwice |
| TC-REC-04 | CSV reconciliation | Duplicate file and reprocess in the UI | Run #1 exists | Upload same file; click 'Reprocess this file' | Warning naming run #1; run #2 marks PAY-100001 'Already settled' | As expected. Warning shown; run #2 'reprocess of run #1'; DB showed one SETTLEMENT entry (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /reconciliation |
| TC-REC-05 | CSV reconciliation | Ledger stays consistent after reconciliation | Settlement posted | Integrity check | Consistent; settlement lines Dr SYS-CLEARING, Cr SYS-BANK | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.ledgerStaysConsistentAfterReconciliation |
| TC-REC-06 | CSV reconciliation | Review and resolve an exception | OPEN record | Resolve without a note; with a note; resolve again | 400; RESOLVED with reviewer and time; 409 NOT_OPEN | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.exceptionsCanBeReviewedAndResolved |
| TC-REC-07 | CSV reconciliation | Resolve from the UI | NOT_FOUND record PAY-999999 | Note 'Bank confirmed this was a test credit, not ours.' | Record shows Resolved with the note | As expected. Record shown as Resolved with the note (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /reconciliation/1 |

## 11. Invalid CSV files

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-CSV-01 | Invalid CSV files | File-level problems | None | Empty file; wrong header; header only; non-UTF-8 bytes; 10,001 rows | EMPTY_FILE; INVALID_HEADER; NO_ROWS; INVALID_ENCODING; TOO_MANY_ROWS | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | SettlementCsvParserTest.rejectsFileLevelProblems |
| TC-CSV-02 | Invalid CSV files | Invalid upload leaves no run behind | Admin signed in | Wrong header; non-.csv file name | 400; count of reconciliation_runs unchanged | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.invalidFilesAreRejectedWithoutSideEffects |
| TC-CSV-03 | Invalid CSV files | Row-level problems do not reject the file | None | Rows with bad reference, bad amount, wrong column count, future date | Each row returned with an error; valid rows still parsed | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | SettlementCsvParserTest.reportsRowLevelProblemsWithoutRejectingTheFile |
| TC-CSV-04 | Invalid CSV files | Valid variants are accepted | None | Optional settlement_date, UTF-8 BOM, CRLF line endings | All rows parsed | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | SettlementCsvParserTest.parsesValidRowsWithOptionalDateBomAndCrlf |

## 12. Mismatched settlement amounts

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-MIS-01 | Mismatched settlement amounts | Mismatch, then corrected file | PROCESSING payment ₹60 | File with ₹59; then a corrected file with ₹60 | AMOUNT_MISMATCH (payment stays PROCESSING); then MATCHED and settled once | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReconciliationTest.correctedFileSettlesThePreviouslyMismatchedPayment |
| TC-MIS-02 | Mismatched settlement amounts | Mismatch details in the UI | PAY-100002 ₹780.50 | Row PAY-100002,780.00 | 'Expected 780.50, bank reported 780.00 (difference -0.50)', review Open | As expected. Message shown exactly (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /reconciliation/1 |

## 13. Reports and exports

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-REP-01 | Reports and exports | Customer dashboard and payment report | Customer with payments | GET /api/dashboard; /api/reports/payments | Correct balance, counts and totals per status | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReportTest.userDashboardAndPaymentReport |
| TC-REP-02 | Reports and exports | CSV exports are scoped to the user | Two customers | GET /api/reports/payments.csv, statement.csv | Attachment payments.csv contains own payments only; statement has DEPOSIT and PAYMENT rows | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReportTest.csvExportsAreScopedToTheUser |
| TC-REP-03 | Reports and exports | Balance report opening/closing | Activity today | Today; up to yesterday | Opening 0, debits 300, credits 800, closing 500; up to yesterday closing 0 | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReportTest.balanceReportReconcilesOpeningAndClosing |
| TC-REP-04 | Reports and exports | Admin statistics and reconciliation report | Runs processed | GET /api/admin/stats; /api/admin/reports/reconciliation | Correct counts of users, payments and open exceptions | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | ReportTest.adminStatsAndReconciliationReport |
| TC-REP-05 | Reports and exports | CSV formula injection is neutralised | None | Cell value '=HYPERLINK(...)' | Every cell quoted; formula-like value prefixed with ' | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | CsvTest.quotesValuesAndNeutralisesFormulas |
| TC-REP-06 | Reports and exports | Admin payment CSV download | Two payments | GET /api/admin/reports/payments.csv | 200 text/csv with PAY-100001 and PAY-100002 | As expected. 200 text/csv;charset=UTF-8 with both payments (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: browser fetch |
| TC-REP-07 | Reports and exports | Reports page figures | Walkthrough data | Open /reports as admin | ₹3,280.50 in 2 payments; balances match §6.3 of the database document | As expected. Figures matched the database (manual walkthrough, local Docker, 27-12-2026) | Pass | Manual: /reports |

## 14. Database operations

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-DB-01 | Database operations | Runs on PostgreSQL with Flyway | Fresh Testcontainers PostgreSQL 16 | Start application context | PostgreSQL 16; flyway_schema_history has V1; system accounts and balancing trigger exist | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | DatabaseSchemaTest.runsOnPostgresWithFlywayMigrations |
| TC-DB-02 | Database operations | Hosted DATABASE_URL is converted to JDBC | None | postgresql://user:p%40ss+w0rd@host:5432/db?sslmode=require | jdbc:postgresql://host:5432/db?sslmode=require; user and decoded password set | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | DatabaseUrlEnvironmentPostProcessorTest (5 tests) |
| TC-DB-03 | Database operations | Outbox relay publishes events | Kafka and Redis containers | Pending outbox events | Events published to 'payments'; failing event moved to 'payments.dlt' | As expected. Integration test passed, mvn verify, 27-12-2026 | Pass | OutboxRelayIT.publishesPendingEventsIncludingDeadLetters |

## 15. Error handling

| Test Case ID | Module | Test Scenario | Preconditions | Test Input | Expected Result | Actual Result | Status | Evidence / test method |
|---|---|---|---|---|---|---|---|---|
| TC-ERR-01 | Error handling | Exceptions are raised, not swallowed | None | Parser error paths | ApiException with code thrown to the caller | As expected. Automated test passed, mvn test, 29-12-2026 | Pass | SettlementCsvParserTest.apiExceptionsAreThrownNotSwallowed |
| TC-ERR-02 | Error handling | Error responses have a uniform shape | Any failing request | e.g. wrong login | JSON {timestamp, status, code, message, fields, details}; no stack trace | As expected. Seen on the live service, 28-12-2026 | Pass | Manual (deployment check) |
| TC-ERR-03 | Error handling | Backend asleep (free hosting cold start) | Render service idle | Open the site, then wait about a minute | First API call may fail (502 seen through Vercel); page shows an error with Retry; works after wake-up | 502 seen on the first call; next call returned normally (28-12-2026). The Retry button was not checked |   | Manual: partly executed |
| TC-ERR-04 | Error handling | Security headers | Live site | HEAD / | Content-Security-Policy and X-Content-Type-Options: nosniff present | As expected. Checked with curl, 28-12-2026 | Pass | Manual (deployment check) |

## 16. Test environment

| Item | Automated tests | Manual walkthrough |
|---|---|---|
| OS | Linux (developer machine) | Linux (developer machine) |
| Java / build | JDK 25 running a Java 21 target, Maven 3 | Docker image eclipse-temurin:21-jre |
| Database | PostgreSQL 16 (postgres:16-alpine via Testcontainers 1.21) | PostgreSQL 16 (Docker Compose) |
| Frameworks | Spring Boot 3.5, JUnit 5, MockMvc, AssertJ | Angular 20 production build |
| Browser | — | Chromium-based browser pane, desktop and 375 px mobile width |
