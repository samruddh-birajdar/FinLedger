# FinLedger — Viva demonstration script

Total time: about **12 minutes**. Two demonstrations, each with what to click, what to say and what the examiner should notice.

## 0. Before the examiner arrives (10 minutes earlier)

| Step | Action |
|---|---|
| 0.1 | **Local (recommended, no internet dependency):** `docker compose up --build -d`, then open http://localhost:8081. **Live alternative:** open https://finledger-sb24.vercel.app and wait until the sign-in page loads; the free backend needs up to a minute to wake |
| 0.2 | Two browser windows: **A** normal window signed in as the admin, **B** private window for the customer |
| 0.3 | Prepare the sample data from `documentation/screenshots/SCREENSHOT_CHECKLIST.md` (*Preparation*, steps 1–3): a customer with ₹50,000 |
| 0.4 | Have `docs/sample-settlement.csv` ready but **do not edit it yet**: you will edit it during demo B |
| 0.5 | Optional terminal for the database: `docker compose exec db psql -U finledger -d finledger` |

---

## Demonstration A: Payment processing and double entry (≈ 6 min)

| # | Do | Say | Examiner sees |
|---|---|---|---|
| A1 | Window B: show the dashboard | "Each customer has a wallet. The balance is a *liability* of the business: money we owe the customer." | ₹50,000.00 balance |
| A2 | Payments → **New payment** | "When this panel opens, the browser generates a unique Idempotency-Key, a UUID. It stays the same if the request is retried." | Form with available balance |
| A3 | Enter *Atlas Logistics*, `HDFC0001234567`, **2500**, *Freight invoice 4411*; click **Pay ₹2,500.00** | "The request is `POST /api/payments` with the session cookie, the CSRF token and the Idempotency-Key." | Notice "PAY-1000nn created · processing · awaiting bank settlement" |
| A4 | Click the payment to open its detail | "Every payment creates one journal entry with two lines. The wallet is **debited** ₹2,500 (it decreases, because a wallet is a liability) and Payments Clearing is **credited** ₹2,500 (money in transit to the bank). Debits equal credits." | Ledger entries: WALLET-n debit 2,500.00, SYS-CLEARING credit 2,500.00 |
| A5 | Ledger (customer) | "The statement shows the running balance stored on each journal line." | 50,000 → 47,500 |
| A6 | New payment with amount **60000** | "The browser warns first, but the server also checks: if the balance is too low, the payment is stored as FAILED, nothing is posted, and the API returns 422." | "This is more than your available balance." |
| A7 | **Duplicate protection (explain, then show the test):** open `PaymentTest.concurrentRetriesCreateExactlyOnePayment` | "The browser never sends two different keys for one click. To prove what happens on retries, this test sends 40 identical requests in parallel: exactly one payment and one journal entry are created. The database has a UNIQUE constraint on user and key, and the account rows are locked with SELECT … FOR UPDATE." | Test code; mention 56/56 tests pass |
| A8 | Window A: Admin → **Overview**, *Ledger integrity* panel | "The integrity check recomputes every balance from the journal. Assets equal liabilities: bank = wallets + clearing." | "Consistent: debits equal credits…" |
| A9 *(optional)* | psql: `select direction, sum(amount) from journal_lines group by direction;` | "Even with SQL, the journal cannot be updated or deleted, and an unbalanced entry fails at COMMIT because of the deferred trigger." | Equal debit and credit totals |

---

## Demonstration B: CSV reconciliation (≈ 6 min)

| # | Do | Say | Examiner sees |
|---|---|---|---|
| B1 | Window B: create a second payment **₹780.50** to *Cedar Trading* (`ICIC0009876`) | "Now two payments are awaiting bank settlement." | PAY references for both payments |
| B2 | Edit `docs/sample-settlement.csv`: first row = your ₹2,500 reference with `2500.00`; second row = the ₹780.50 reference with **`780.00`**; keep `PAY-999999,10.00` | "This simulates the bank's settlement report. I deliberately put a 50-paise difference and a reference we never issued." | The CSV file |
| B3 | Window A: Reconciliation → choose the file → **Reconcile** | "`POST /api/admin/reconciliation/runs`, admin only. The whole file is processed in one transaction. First the server computes a SHA-256 hash to detect a file that was already processed." | Run page opens |
| B4 | Point at the counters | "Each row is matched by **reference**. Same amount and payment still processing: **Matched**, and the payment is settled with *Dr Clearing / Cr Bank*. Different amount: **Amount mismatch**, the payment stays open. Unknown reference: **Not found**." | 1 matched, 1 mismatch, 1 not found |
| B5 | Show the mismatch row | "Exceptions are never auto-corrected; they are stored with review status Open for a person to investigate." | "Expected 780.50, bank reported 780.00 (difference -0.50)" |
| B6 | Explain **Missing in file** | "Any payment still awaiting settlement that the bank did *not* report is listed as Missing in file. It shows 0 now, because both of our processing payments appeared in the file." | Missing in file: 0 |
| B7 | Upload the **same file again** | "The same content has the same hash, so it is refused. This prevents settling twice." | Duplicate-file warning with *Reprocess this file* |
| B8 | Click **Reprocess this file** | "Reprocessing is allowed, but a settled payment is reported as Already settled and nothing is posted. The database also has a UNIQUE (entry_type, source_id) constraint, so a second settlement entry is impossible." | Run #2: "Already settled earlier; no new ledger entry was made" |
| B9 | Resolve the *Not found* record with a note | "The reviewer, time and note are stored for the audit trail." | Status Resolved |
| B10 | Window B: open the ₹2,500 payment | "The customer now sees Settled, with the settlement lines and its reconciliation history." | Status Settled; settlement lines |
| B11 | Admin → Reports → **CSV** | "Reports can be filtered by date and exported. Exported cells are protected against spreadsheet formula injection." | Downloaded CSV |

---

## If something goes wrong

| Problem | What to do / say |
|---|---|
| Live site shows an error on the first click | Free Render hosting was asleep; click *Retry* after ~30 s. This is why the local Docker stack is recommended for the viva |
| Upload says DUPLICATE_FILE in step B3 | The file was uploaded before; change one amount or use *Reprocess this file* |
| You were signed out | Sessions are stored in server memory; a restart signs everyone out (a documented limitation) |
