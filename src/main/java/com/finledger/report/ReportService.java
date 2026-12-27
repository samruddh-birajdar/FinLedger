package com.finledger.report;

import com.finledger.common.DateRange;
import com.finledger.ledger.Account;
import com.finledger.ledger.AccountRepository;
import com.finledger.ledger.AccountType;
import com.finledger.ledger.JournalLine;
import com.finledger.ledger.JournalLineRepository;
import com.finledger.ledger.LedgerDtos.AccountView;
import com.finledger.ledger.LedgerQueryService;
import com.finledger.ledger.LedgerService;
import com.finledger.payment.Payment;
import com.finledger.payment.PaymentDtos.PaymentView;
import com.finledger.payment.PaymentRepository;
import com.finledger.payment.PaymentService;
import com.finledger.payment.PaymentStatus;
import com.finledger.reconciliation.ReconciliationDtos.RunView;
import com.finledger.reconciliation.ReconciliationRecord;
import com.finledger.reconciliation.ReconciliationRecordRepository;
import com.finledger.reconciliation.ReconciliationRunRepository;
import com.finledger.reconciliation.ReconciliationService;
import com.finledger.reconciliation.ReviewStatus;
import com.finledger.report.ReportDtos.*;
import com.finledger.user.Role;
import com.finledger.user.UserRepository;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dashboards and reports. Every number is calculated from the database at request time. */
@Service
@Transactional(readOnly = true)
public class ReportService {
    private static final Instant EPOCH = Instant.parse("2000-01-01T00:00:00Z");
    private static final Instant END = Instant.parse("9999-01-01T00:00:00Z");

    private final PaymentRepository payments;
    private final PaymentService paymentService;
    private final ReportRepository reports;
    private final AccountRepository accounts;
    private final JournalLineRepository lines;
    private final LedgerService ledger;
    private final LedgerQueryService ledgerQueries;
    private final UserRepository users;
    private final ReconciliationRunRepository runs;
    private final ReconciliationRecordRepository records;
    private final ReconciliationService reconciliation;

    public ReportService(PaymentRepository payments, PaymentService paymentService, ReportRepository reports,
                         AccountRepository accounts, JournalLineRepository lines, LedgerService ledger,
                         LedgerQueryService ledgerQueries, UserRepository users, ReconciliationRunRepository runs,
                         ReconciliationRecordRepository records, ReconciliationService reconciliation) {
        this.payments = payments;
        this.paymentService = paymentService;
        this.reports = reports;
        this.accounts = accounts;
        this.lines = lines;
        this.ledger = ledger;
        this.ledgerQueries = ledgerQueries;
        this.users = users;
        this.runs = runs;
        this.records = records;
        this.reconciliation = reconciliation;
    }

    public UserDashboard userDashboard(Long userId) {
        Instant monthStart = LocalDate.now(DateRange.ZONE).withDayOfMonth(1).atStartOfDay(DateRange.ZONE).toInstant();
        var recent = payments.findAll(PaymentService.specification(new PaymentService.Filter(userId, null, null, null, null, null)),
            PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt", "id"))).map(PaymentView::of).getContent();
        return new UserDashboard(AccountView.of(ledger.walletOf(userId)), byStatus(userId, EPOCH, END),
            payments.totalPaidSince(userId, monthStart), recent);
    }

    public AdminStats adminStats() {
        Instant today = LocalDate.now(DateRange.ZONE).atStartOfDay(DateRange.ZONE).toInstant();
        List<StatusTotal> todayTotals = byStatus(null, today, END);
        long todayCount = todayTotals.stream().mapToLong(StatusTotal::count).sum();
        BigDecimal todayVolume = todayTotals.stream().filter(t -> t.status() != PaymentStatus.FAILED)
            .map(StatusTotal::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        RunView last = runs.findFirstByOrderByIdDesc().map(r -> reconciliation.run(r.getId())).orElse(null);
        return new AdminStats(users.count(), users.countByEnabled(true), users.countByRole(Role.ADMIN),
            byStatus(null, EPOCH, END), todayCount, todayVolume,
            ledger.systemAccount(Account.BANK).getBalance(), ledger.systemAccount(Account.CLEARING).getBalance(),
            accounts.totalWalletBalance(), records.countByReviewStatus(ReviewStatus.OPEN), last,
            ledgerQueries.integrity().consistent(), Instant.now());
    }

    public PaymentReport paymentReport(Long userId, LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        List<StatusTotal> totals = byStatus(userId, range.fromOrMin(), range.toOrMax());
        List<DailyTotal> daily = reports.dailyPayments(userId, range.fromOrMin(), range.toOrMax()).stream()
            .map(r -> new DailyTotal(toLocalDate(r[0]), ((Number) r[1]).longValue(), (BigDecimal) r[2])).toList();
        return new PaymentReport(from, to, totals.stream().mapToLong(StatusTotal::count).sum(),
            totals.stream().map(StatusTotal::amount).reduce(BigDecimal.ZERO, BigDecimal::add), totals, daily);
    }

    public List<Payment> paymentsFor(Long userId, LocalDate from, LocalDate to) {
        return paymentService.list(new PaymentService.Filter(userId, null, null, DateRange.of(from, to), null, null));
    }

    /** Opening balance, period debits and credits, and closing balance for every account. */
    public BalanceReport balances(LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        Map<Long, Object[]> inPeriod = byAccount(lines.totalsByAccount(range.fromOrMin(), range.toOrMax()));
        Map<Long, Object[]> afterPeriod = byAccount(lines.totalsByAccount(range.toOrMax(), END));
        List<BalanceRow> rows = new ArrayList<>();
        for (Account a : accounts.findAllByOrderByIdAsc()) {
            BigDecimal[] period = debitCredit(inPeriod.get(a.getId()));
            BigDecimal[] after = debitCredit(afterPeriod.get(a.getId()));
            BigDecimal closing = a.getBalance().subtract(net(a.getType(), after));
            BigDecimal opening = closing.subtract(net(a.getType(), period));
            rows.add(new BalanceRow(a.getCode(), a.getName(), a.getType(), opening, period[0], period[1], closing));
        }
        return new BalanceReport(from, to, rows);
    }

    public ReconciliationReport reconciliationReport(LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        var runList = runs.findInRange(range.fromOrMin(), range.toOrMax()).stream()
            .map(r -> reconciliation.run(r.getId())).toList();
        var outcomes = reports.outcomes(range.fromOrMin(), range.toOrMax()).stream()
            .map(r -> new OutcomeTotal(r[0].toString(), ((Number) r[1]).longValue())).toList();
        return new ReconciliationReport(from, to, runList.size(), outcomes,
            records.countByReviewStatus(ReviewStatus.OPEN), runList);
    }

    public List<ReconciliationRecord> reconciliationRecords(LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        return records.findInRange(range.fromOrMin(), range.toOrMax());
    }

    public List<JournalLine> journalLines(Long accountId, LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        return lines.findForReport(accountId, range.fromOrMin(), range.toOrMax());
    }

    public Long walletId(Long userId) {
        return ledger.walletOf(userId).getId();
    }

    private List<StatusTotal> byStatus(Long userId, Instant from, Instant to) {
        Map<PaymentStatus, StatusTotal> found = new EnumMap<>(PaymentStatus.class);
        for (Object[] r : payments.summarizeByStatus(userId, from, to)) {
            var status = (PaymentStatus) r[0];
            found.put(status, new StatusTotal(status, ((Number) r[1]).longValue(), (BigDecimal) r[2]));
        }
        return Arrays.stream(PaymentStatus.values())
            .map(s -> found.getOrDefault(s, new StatusTotal(s, 0, BigDecimal.ZERO.setScale(2)))).toList();
    }

    private static Map<Long, Object[]> byAccount(List<Object[]> rows) {
        Map<Long, Object[]> map = new HashMap<>();
        rows.forEach(r -> map.put((Long) r[0], r));
        return map;
    }

    private static BigDecimal[] debitCredit(Object[] row) {
        return row == null ? new BigDecimal[] {BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2)}
            : new BigDecimal[] {(BigDecimal) row[1], (BigDecimal) row[2]};
    }

    private static BigDecimal net(AccountType type, BigDecimal[] dc) {
        return type == AccountType.ASSET ? dc[0].subtract(dc[1]) : dc[1].subtract(dc[0]);
    }

    private static LocalDate toLocalDate(Object value) {
        return value instanceof Date d ? d.toLocalDate() : (LocalDate) value;
    }
}
