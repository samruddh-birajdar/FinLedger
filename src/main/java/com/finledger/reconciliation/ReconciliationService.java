package com.finledger.reconciliation;

import com.finledger.common.ApiException;
import com.finledger.common.DateRange;
import com.finledger.common.Money;
import com.finledger.common.PageResponse;
import com.finledger.common.Paging;
import com.finledger.ledger.Account;
import com.finledger.ledger.LedgerService;
import com.finledger.payment.Payment;
import com.finledger.payment.PaymentRepository;
import com.finledger.payment.PaymentService;
import com.finledger.payment.PaymentStatus;
import com.finledger.reconciliation.ReconciliationDtos.RecordView;
import com.finledger.reconciliation.ReconciliationDtos.RunView;
import com.finledger.reconciliation.SettlementCsvParser.Row;
import com.finledger.security.AppPrincipal;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Matches a bank settlement file against internal payments.
 * <p>The whole file is processed in one database transaction: either every row's outcome and every settlement
 * posting is saved, or (on any error) nothing is. Re-sending a file is safe: the same file is refused unless
 * "reprocess" is requested, and on reprocessing already-settled payments are reported as ALREADY_SETTLED and are
 * never posted again (status check + unique (SETTLEMENT, payment) journal key).</p>
 */
@Service
public class ReconciliationService {
    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);
    private static final int MAX_MISSING_REPORTED = 10_000;

    @PersistenceContext
    private EntityManager em;
    private final ReconciliationRunRepository runs;
    private final ReconciliationRecordRepository records;
    private final PaymentRepository payments;
    private final PaymentService paymentService;
    private final LedgerService ledger;

    public ReconciliationService(ReconciliationRunRepository runs, ReconciliationRecordRepository records,
                                 PaymentRepository payments, PaymentService paymentService, LedgerService ledger) {
        this.runs = runs;
        this.records = records;
        this.payments = payments;
        this.paymentService = paymentService;
        this.ledger = ledger;
    }

    @Transactional
    public RunView process(AppPrincipal admin, String originalFileName, byte[] content, boolean reprocess) {
        String fileName = safeFileName(originalFileName);
        String hash = sha256(content);
        var previous = runs.findFirstByFileHashOrderByIdDesc(hash);
        if (previous.isPresent() && !reprocess) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "DUPLICATE_FILE",
                "This file was already processed in run #" + previous.get().getId()
                    + ". Choose 'reprocess' to run it again; settled payments will not be posted twice.",
                Map.of("runId", previous.get().getId()));
        }
        List<Row> rows = SettlementCsvParser.parse(content);

        // Lock clearing and bank first (same order as payments and cancellations) so nothing changes underneath us.
        Account clearing = ledger.systemAccount(Account.CLEARING);
        Account bank = ledger.systemAccount(Account.BANK);
        ledger.lock(List.of(clearing.getId(), bank.getId()));

        Instant startedAt = Instant.now();
        ReconciliationRun run = runs.save(new ReconciliationRun(fileName, hash,
            previous.map(ReconciliationRun::getId).orElse(null), admin.id()));
        List<ReconciliationRecord> results = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (Row row : rows) {
            results.add(reconcileRow(run, row, seen, admin.id(), startedAt));
        }
        em.flush();
        int reportedMissing = 0;
        for (Payment p : payments.findProcessingCreatedBefore(startedAt)) {
            if (seen.contains(p.getReference())) continue;
            if (reportedMissing++ == MAX_MISSING_REPORTED) break;
            results.add(new ReconciliationRecord(run, null, p.getReference(), null, p.getAmount(), p.getId(),
                Outcome.MISSING_IN_FILE, "Payment is awaiting settlement but is not in this file"));
        }

        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        results.forEach(r -> counts.merge(r.getOutcome(), 1, Integer::sum));
        run.count(counts, rows.size());
        records.saveAll(results);
        log.info("Reconciliation run {} by admin {}: {}", run.getId(), admin.id(), counts);
        return RunView.of(run);
    }

    private ReconciliationRecord reconcileRow(ReconciliationRun run, Row row, Set<String> seen, Long adminId,
                                              Instant now) {
        if (!row.valid()) {
            return new ReconciliationRecord(run, row.lineNumber(), row.reference(), null, null, null,
                Outcome.INVALID_ROW, row.error());
        }
        if (!seen.add(row.reference())) {
            return new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(), null, null,
                Outcome.DUPLICATE_IN_FILE, "Reference appears more than once in the file; only the first row was used");
        }
        Payment p = payments.lockByReference(row.reference()).orElse(null);
        if (p == null) {
            return new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(), null, null,
                Outcome.NOT_FOUND, "No payment with this reference exists in FinLedger");
        }
        em.refresh(p);
        BigDecimal expected = p.getAmount();
        return switch (p.getStatus()) {
            case PROCESSING -> {
                if (Money.same(expected, row.amount())) {
                    Instant settledAt = row.settlementDate() == null ? now
                        : row.settlementDate().atStartOfDay(DateRange.ZONE).toInstant();
                    if (settledAt.isBefore(p.getCreatedAt())) settledAt = p.getCreatedAt();
                    paymentService.settle(p, row.amount(), settledAt, adminId);
                    yield new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(), expected,
                        p.getId(), Outcome.MATCHED, "Amounts agree; payment settled");
                }
                yield new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(), expected,
                    p.getId(), Outcome.AMOUNT_MISMATCH, "Expected " + expected + ", bank reported " + row.amount()
                    + " (difference " + row.amount().subtract(expected) + ")");
            }
            case SETTLED -> Money.same(p.getSettledAmount(), row.amount())
                ? new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(), expected, p.getId(),
                    Outcome.ALREADY_SETTLED, "Already settled earlier; no new ledger entry was made")
                : new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(), expected, p.getId(),
                    Outcome.INVALID_STATE, "Already settled for " + p.getSettledAmount() + " but the file reports " + row.amount());
            case CANCELLED, FAILED -> new ReconciliationRecord(run, row.lineNumber(), row.reference(), row.amount(),
                expected, p.getId(), Outcome.INVALID_STATE,
                "Payment is " + p.getStatus() + " but appears in the settlement file");
        };
    }

    @Transactional(readOnly = true)
    public PageResponse<RunView> runs(DateRange range, int page, int size) {
        return PageResponse.of(runs.search(range.fromOrMin(), range.toOrMax(), Paging.of(page, size, Sort.unsorted())),
            RunView::of);
    }

    @Transactional(readOnly = true)
    public RunView run(Long id) {
        return runs.findById(id).map(RunView::of).orElseThrow(() -> ApiException.notFound("Reconciliation run"));
    }

    @Transactional(readOnly = true)
    public PageResponse<RecordView> records(Long runId, Outcome outcome, ReviewStatus review, int page, int size) {
        return PageResponse.of(records.search(runId, outcome, review, Paging.of(page, size, Sort.unsorted())),
            RecordView::of);
    }

    @Transactional
    public RecordView resolve(AppPrincipal admin, Long recordId, String note) {
        ReconciliationRecord record = records.findById(recordId)
            .orElseThrow(() -> ApiException.notFound("Reconciliation record"));
        record.resolve(admin.id(), note.trim());
        log.info("Admin {} resolved reconciliation record {}", admin.id(), recordId);
        return RecordView.of(record);
    }

    static String safeFileName(String name) {
        if (name == null || name.isBlank()) return "settlement.csv";
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        if (base.isEmpty()) return "settlement.csv";
        return base.length() > 255 ? base.substring(0, 255) : base;
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Small sample used by the UI's "download template" link. */
    public static byte[] template() {
        return "reference,amount,settlement_date\r\nPAY-100001,2500.00,2026-12-27\r\n".getBytes(StandardCharsets.UTF_8);
    }
}
