package com.finledger.report;

import com.finledger.ledger.AccountType;
import com.finledger.ledger.LedgerDtos.AccountView;
import com.finledger.payment.PaymentDtos.PaymentView;
import com.finledger.payment.PaymentStatus;
import com.finledger.reconciliation.ReconciliationDtos.RunView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ReportDtos {
    private ReportDtos() {}

    public record StatusTotal(PaymentStatus status, long count, BigDecimal amount) {}

    public record DailyTotal(LocalDate date, long count, BigDecimal amount) {}

    public record PaymentReport(LocalDate from, LocalDate to, long totalCount, BigDecimal totalAmount,
                                List<StatusTotal> byStatus, List<DailyTotal> daily) {}

    public record BalanceRow(String code, String name, AccountType type, BigDecimal openingBalance,
                             BigDecimal debits, BigDecimal credits, BigDecimal closingBalance) {}

    public record BalanceReport(LocalDate from, LocalDate to, List<BalanceRow> accounts) {}

    public record OutcomeTotal(String outcome, long count) {}

    public record ReconciliationReport(LocalDate from, LocalDate to, int runs, List<OutcomeTotal> outcomes,
                                       long openExceptions, List<RunView> runList) {}

    public record UserDashboard(AccountView account, List<StatusTotal> byStatus, BigDecimal paidThisMonth,
                                List<PaymentView> recent) {}

    public record AdminStats(long users, long enabledUsers, long admins, List<StatusTotal> paymentsByStatus,
                             long paymentsToday, BigDecimal volumeToday, BigDecimal bankBalance,
                             BigDecimal clearingBalance, BigDecimal walletBalances, long openExceptions,
                             RunView lastRun, boolean ledgerConsistent, Instant generatedAt) {}
}
