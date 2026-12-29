# FinLedger — Academic documentation package

SPPU BSc Computer Science, Semester VI major project: **FinLedger: Financial Ledger and Payment Reconciliation System**.

| Folder / file | Contents |
|---|---|
| [`../PROJECT_REPORT.md`](../PROJECT_REPORT.md) | The project report in the 27 SPPU sections, with all diagrams embedded |
| [`FinLedger_Project_Report.pdf`](FinLedger_Project_Report.pdf) | Printable A4 PDF of the report |
| [`../SYNOPSIS.md`](../SYNOPSIS.md) | Project synopsis |
| [`../PROJECT_GAP_ANALYSIS.md`](../PROJECT_GAP_ANALYSIS.md) | Audit of the original code and completion status |
| [`diagrams/`](diagrams/README.md) | 14 diagrams (DFD 0/1/2, ER, use case, class ×2, sequence ×2, activity ×2, state, architecture): Mermaid sources, SVG and PNG |
| [`database/DATABASE_DESIGN.md`](database/DATABASE_DESIGN.md) | Data dictionary, keys, relationships, constraints, indexes, Flyway, transactions, double-entry bookkeeping |
| [`test-cases/TEST_CASES.md`](test-cases/TEST_CASES.md) | 75 test cases with evidence (also as `TEST_CASES.csv` for Excel/Word) |
| [`screenshots/SCREENSHOT_CHECKLIST.md`](screenshots/SCREENSHOT_CHECKLIST.md) | 29 screens to capture, each with its purpose and report caption. Put your PNGs in this folder |
| [`viva-preparation/VIVA_GUIDE.md`](viva-preparation/VIVA_GUIDE.md) | Explanations of 14 topics and 35 likely examiner questions with answers |
| [`demonstration/DEMO_SCRIPT.md`](demonstration/DEMO_SCRIPT.md) | Step-by-step viva demonstration: payments and reconciliation |

## Verified facts vs. what is still yours to do

**Verified (with evidence):**
* `mvn test`: 56 of 56 tests pass on PostgreSQL 16 (29-12-2026).
* `mvn verify` relay test passes (27-12-2026).
* The manual walkthrough on Docker was completed (27-12-2026).
* Live-site checks passed (28-12-2026).

**Still to do before submission:**
1. Fill in the title page, certificate and acknowledgement in `PROJECT_REPORT.md`, then regenerate the PDF (see below).
2. Capture the screenshots in the checklist and insert them in report §22.
3. Execute the 4 open test cases in `TEST_CASES.md` and fill in their results.
4. Sign in to the live site as admin once, to confirm it works end to end for you.

## Regenerating the PDF

The PDF is produced from `PROJECT_REPORT.md` by `documentation/build-pdf.mjs`. It needs Node.js and Google Chrome, and it installs the `marked` package the first time:

```bash
cd documentation && npm install --no-save marked@15 && node build-pdf.mjs
```
