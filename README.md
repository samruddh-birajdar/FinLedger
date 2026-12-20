# FinLedger

[Spring Boot + Angular](https://finledger-sb24.onrender.com) · [Live application](https://finledger-sb24.vercel.app)

![Payment reconciliation with settlement differences and status filters](docs/workspace.png)

## Payment reconciliation with double-entry transfers

Create a payment, then open the ledger to inspect both postings. The opening balance is INR 10,000,000. The six example payments are historical fixtures, excluded from opening balances. Open TX-1086 and compare 24,000 against 24,500 to flag a discrepancy.

## Transaction boundary

* POST /api accepts {"id":"TX-1200","title":"Supplier","amount":125,"action":"create"}. Amounts are positive whole INR. Replaying the same command returns the current snapshot. Conflicting data returns 409.
* The transaction locks operating and settlement accounts in that order. It validates funds, writes two opposite signed postings and saves an outbox event. A unique workspace/reference constraint guards against duplicate payments.
* GET /api/ledger returns both balances and the journal. Retain the session cookie to reuse the workspace. This is a single-node demo with no customer authentication. The database retains data, but a new browser session starts a fresh workspace.
* POST /api/settlements accepts text/csv up to 2,000 ASCII characters. Spring Batch checkpoints every ten rows. A failed chunk rolls back. Fix missing payment references and resubmit the same file in the same workspace to restart. A completed file is skipped.

```csv
reference,amount
TX-1086,24500
TX-1085,8400
```

## Event delivery

The optional relay acquires an expiring Redis lease per event and locks its database row. It marks a message sent only after Kafka acknowledges delivery. Failed sends back off exponentially. After three failures the relay targets payments.dlt. Delivery is at least once, so consumers must deduplicate on the Kafka record key. The free demo stores events without publishing them. Enable the relay with EVENTS_ENABLED=true, SPRING_DATA_REDIS_HOST and SPRING_KAFKA_BOOTSTRAP_SERVERS. The integration suite starts PostgreSQL, Kafka and Redis automatically.

## Run and verify

Java 21, Spring Boot, Hibernate, Angular 20. The Docker image serves the UI and API on one origin. Run these commands from the repository root.

```sh
docker build -t finledger .
docker run --rm -p 127.0.0.1:8081:8080 finledger
# In a second shell
mvn test
mvn -Dtest=DeskTest,PostgresIT test
k6 run load.js
```

The public Render instance and default Docker image use embedded H2, reset on restart and support at most 200 records per workspace. Vercel serves Angular and forwards API requests to this Render service through same-origin rewrites. Allow about a minute for the first request after inactivity. Startup shows read-only examples while the server wakes. Use the explicit local demo link to work in this tab without sending records to the API. Local changes are separate from the server. Use only synthetic data. For PostgreSQL set DB_URL (JDBC), DB_USER and DB_PASSWORD, or use the local Compose file below. Integration tests require Docker. k6 targets the local sandbox only.

```sh
export DB_PASSWORD="$(openssl rand -hex 24)"
docker compose up --build
```

Keep the same password when reusing the database volume. For production, replace schema auto-update with versioned migrations and add operational controls before using customer data.

## Local test run

See [k6 output](benchmarks/k6.txt). Ten virtual users against a loopback Spring Boot server with PostgreSQL 15. Synthetic, short functional load test. No external dependencies in the request path beyond PostgreSQL. These numbers do not predict hosted capacity.

## Vercel deployment

Deploy the web directory using web/vercel.json. It includes the build command and routing rules. If deploying the compiled dist/desk/browser directory directly, copy only the rewrites and headers into its vercel.json. Keep the Render destination fixed to your own service.
