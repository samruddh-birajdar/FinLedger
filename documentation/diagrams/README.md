# FinLedger — System design diagrams

Every diagram was drawn from the source code and the Flyway migration in this repository (commit `7ddee53`, 29 Dec 2026). Each one has an editable Mermaid source and two rendered versions:

| Folder | Contents |
|---|---|
| `src/` | Mermaid source (`.mmd`), editable in any text editor or at https://mermaid.live |
| `svg/` | Vector images: best for the printed report (sharp at any zoom) |
| `png/` | Raster images at 2× scale: for Word or Google Docs |

| No. | Diagram | File | Based on |
|---|---|---|---|
| Fig. 1 | System architecture and deployment | `13-architecture` | `SecurityConfig`, controllers, services, `render.yaml`, `web/vercel.json` |
| Fig. 2 | DFD Level 0: context diagram | `01-dfd-level0-context` | REST API in the controllers |
| Fig. 3 | DFD Level 1 | `02-dfd-level1` | services and tables |
| Fig. 4 | DFD Level 2: payment processing (process 3.0) | `03-dfd-level2-payment` | `PaymentService.create`, `cancel` |
| Fig. 5 | DFD Level 2: reconciliation (process 5.0) | `04-dfd-level2-reconciliation` | `ReconciliationService.process`, `SettlementCsvParser` |
| Fig. 6 | Entity-relationship diagram | `05-er-diagram` | `V1__initial_schema.sql` |
| Fig. 7 | Use case diagram | `06-use-case` | `SecurityConfig` URL rules, Angular routes |
| Fig. 8 | Class diagram: domain model | `07a-class-diagram-domain` | JPA entities |
| Fig. 9 | Class diagram: service layer | `07b-class-diagram-services` | `@Service` classes |
| Fig. 10 | Sequence diagram: payment processing | `08-sequence-payment` | `POST /api/payments` |
| Fig. 11 | Sequence diagram: CSV reconciliation | `09-sequence-reconciliation` | `POST /api/admin/reconciliation/runs` |
| Fig. 12 | Activity diagram: payment processing | `10-activity-payment` | `PaymentService` |
| Fig. 13 | Activity diagram: reconciliation | `11-activity-reconciliation` | `ReconciliationService` |
| Fig. 14 | State diagram: payment lifecycle | `12-state-payment` | `PaymentStatus`, `Payment.fail/cancel/settle` |

## Notation

* **DFDs** use Yourdon–DeMarco symbols as far as Mermaid allows: a rectangle is an external entity, a circle is a process (numbered 1.0, 3.1 …), a cylinder is a data store (D1 … D7, named after the PostgreSQL tables), and arrows are labelled data flows.
* **ER diagram** uses crow's-foot notation: `||` exactly one, `o|` zero or one, `o{` zero or many, `|{` one or many. Columns are marked PK, FK and UK (unique).
* **Use case diagram**: Mermaid has no native UML use-case type. Actors are drawn as rectangles, use cases as rounded (stadium) shapes, and «include» relationships as dashed arrows.
* **Activity diagrams**: a filled circle is the start and the end, a rectangle is an action, and a diamond is a decision.
* Account codes (`SYS-BANK`, `SYS-CLEARING`, `WALLET-n`), statuses and outcome names are written exactly as they appear in the code and database.

## One modelling detail to know for the viva

`journal_entries.source_id` refers to `deposits.id` when `entry_type = 'DEPOSIT'` and to `payments.id` for the other three entry types. Because one column points at two tables, PostgreSQL cannot enforce it with a FOREIGN KEY. Integrity comes from the `UNIQUE (entry_type, source_id)` constraint and from the services, which always post in the same transaction as the document they belong to. The ER diagram therefore shows this as a note, not as a relationship line.

## Re-rendering after a change

Install the Mermaid CLI once: `npm install -g @mermaid-js/mermaid-cli`. Then run, from this folder:

```bash
for f in src/*.mmd; do n=$(basename "$f" .mmd); mmdc -b white -i "$f" -o "svg/$n.svg"; mmdc -b white -s 2 -i "$f" -o "png/$n.png"; done
```
