# FinLedger — Screenshot checklist

Capture these from **your own running application**: either the local stack (`docker compose up --build`, http://localhost:8081) or the live site (https://finledger-sb24.vercel.app). Save each image in this folder as `SS-NN-short-name.png`; the file names below are suggestions. Insert them in `PROJECT_REPORT.md` §22 using the captions given.

No screenshots are included in the repository yet. Every screen below exists in the Angular application (`web/src/app/app.routes.ts`).

## Preparation: sample data that makes every screen meaningful

Do this once, in this order:

1. Sign in as the administrator (email and password from `.env`, or from the Render *Environment* tab for the live site).
2. In a private window, **register** a customer, for example *Asha Rao*.
3. As admin: **Users → Deposit** ₹50,000 to that customer.
4. As the customer: create two payments: **₹2,500.00** to *Atlas Logistics* (account `HDFC0001234567`) and **₹780.50** to *Cedar Trading* (`ICIC0009876`). The references will be `PAY-1000nn`; note them.
5. Edit `docs/sample-settlement.csv` so that its references are your two payment references. Keep the second amount **780.00**, a deliberate 50-paise mismatch, and keep the unknown `PAY-999999` row.

Capture at 100 % browser zoom with a window about 1280 px wide. For SS-25, set the browser's device toolbar to 375 px.

## Checklist

| No. | Screen (route) | Signed in as | What it should demonstrate | Suggested caption | Done |
|---|---|---|---|---|---|
| SS-01 | Sign-in (`/login`) | — | Login form; link to registration | Fig. 22.1: Sign-in page | ☐ |
| SS-02 | Registration (`/register`) with an invalid password | — | Client-side validation: "8–72 characters with at least one letter and one digit" | Fig. 22.2: Registration form with password validation | ☐ |
| SS-03 | Sign-in error | — | Wrong password: "Incorrect email or password" (same message for unknown email) | Fig. 22.3: Generic error on failed sign-in | ☐ |
| SS-04 | Customer dashboard (`/dashboard`) before the deposit | Customer | Empty state: ₹0.00 wallet with the message that an administrator must record a deposit | Fig. 22.4: New customer dashboard (empty wallet) | ☐ |
| SS-05 | Admin overview (`/admin`) | Admin | Settlement bank = wallets + clearing; users; payments today; open exceptions; **Ledger integrity: Consistent** | Fig. 22.5: Administrator operations overview | ☐ |
| SS-06 | User management (`/admin/users`) | Admin | User list with role, wallet, status; Deposit / Disable / Make admin actions | Fig. 22.6: User management | ☐ |
| SS-07 | Deposit panel and success notice | Admin | Deposit form; notice "DEP-1000nn: deposited to WALLET-n. New balance ₹50,000.00" | Fig. 22.7: Recording a deposit | ☐ |
| SS-08 | New payment panel (`/payments`, *New payment*) | Customer | Payee, account, amount, description; available balance; "Pay ₹2,500.00" button | Fig. 22.8: Payment creation | ☐ |
| SS-09 | Over-balance warning | Customer | Amount above balance: "This is more than your available balance." | Fig. 22.9: Insufficient-balance validation | ☐ |
| SS-10 | Payment history with filters (`/payments`) | Customer | List with status pills; search, status, date and amount filters; *Export CSV* | Fig. 22.10: Payment history and filters | ☐ |
| SS-11 | Payment detail (`/payments/{id}`) | Customer | Status, payee, amount; **Ledger entries: Dr WALLET-n, Cr SYS-CLEARING**; Cancel button | Fig. 22.11: Payment detail with its double-entry postings | ☐ |
| SS-12 | Cancelled payment detail | Customer | (Use a third, cancelled payment) status Cancelled and the PAYMENT_REVERSAL lines Dr SYS-CLEARING, Cr WALLET | Fig. 22.12: Cancellation posted as a reversal entry | ☐ |
| SS-13 | Wallet statement (`/ledger`) | Customer | Running balance after each deposit/payment; date filter | Fig. 22.13: Customer wallet statement | ☐ |
| SS-14 | General ledger: accounts (`/admin/ledger`) | Admin | Account balances of SYS-BANK, SYS-CLEARING and wallets | Fig. 22.14: Chart of accounts and balances | ☐ |
| SS-15 | General ledger: journal (`/admin/ledger`, Journal section) | Admin | Journal entries with their debit and credit lines | Fig. 22.15: General journal | ☐ |
| SS-16 | Reconciliation upload (`/reconciliation`) | Admin | Upload panel, file chosen, explanation of outcomes | Fig. 22.16: Settlement file upload | ☐ |
| SS-17 | Run result (`/reconciliation/{id}`) | Admin | Counters: matched, mismatch, not found, invalid row; records table | Fig. 22.17: Reconciliation results | ☐ |
| SS-18 | Mismatch detail (same page, filter *Amount mismatch*) | Admin | "Expected 780.50, bank reported 780.00 (difference -0.50)", review Open | Fig. 22.18: Amount mismatch flagged for review | ☐ |
| SS-19 | Payment detail after settlement | Customer or admin | Status Settled; three lines (payment + settlement) and the reconciliation history | Fig. 22.19: Settled payment with settlement entry | ☐ |
| SS-20 | Duplicate file warning | Admin | Same file again: "This file was already processed in run #n…" with *Reprocess this file* | Fig. 22.20: Duplicate settlement file detection | ☐ |
| SS-21 | Reprocess result | Admin | Run "reprocess of run #n"; PAY row "Already settled earlier; no new ledger entry was made" | Fig. 22.21: Safe reprocessing (no double posting) | ☐ |
| SS-22 | Resolve exception | Admin | Resolution note entered; record shows Resolved with note | Fig. 22.22: Resolving a reconciliation exception | ☐ |
| SS-23 | Reports (`/reports`) | Admin | Date range; payment report; account balances (opening, debits, credits, closing); reconciliation summary | Fig. 22.23: Reports with date filter | ☐ |
| SS-24 | CSV export opened in a spreadsheet | Admin or customer | Downloaded `payments.csv` (or journal CSV) opened in Excel/LibreOffice | Fig. 22.24: CSV export | ☐ |
| SS-25 | Mobile layout (375 px) | Any | Responsive layout of the dashboard or overview on a phone-sized screen | Fig. 22.25: Responsive mobile layout | ☐ |
| SS-26 | Profile (`/profile`) | Customer | Personal details and change-password form | Fig. 22.26: Profile and password change | ☐ |
| SS-27 | Access control | Customer | Customer typing `/admin`: redirected away; no admin links in the menu | Fig. 22.27: Role-based navigation | ☐ |
| SS-28 | Tests passing | — | Terminal output of `mvn test` ending "Tests run: 56, Failures: 0, Errors: 0" and BUILD SUCCESS | Fig. 22.28: Automated test results | ☐ |
| SS-29 | Database proof (optional) | — | `psql` query showing Σ debit = Σ credit, or the Render database page | Fig. 22.29: Ledger totals verified in PostgreSQL | ☐ |

## Tips

* Hide your real email address and the admin password: crop, or use a demo email such as `admin@example.com` locally.
* Take SS-05 and SS-23 **after** reconciliation, so the figures are non-trivial.
* Free Render hosting sleeps when idle. Open the live site a minute before capturing.
