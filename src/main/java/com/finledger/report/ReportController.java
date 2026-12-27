package com.finledger.report;

import com.finledger.common.Csv;
import com.finledger.common.DateRange;
import com.finledger.ledger.JournalLine;
import com.finledger.payment.Payment;
import com.finledger.reconciliation.ReconciliationRecord;
import com.finledger.report.ReportDtos.*;
import com.finledger.security.AppPrincipal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * JSON reports for the UI and CSV downloads. /api/reports/** is scoped to the signed-in user's own data;
 * /api/admin/** covers everyone and requires ADMIN.
 */
@RestController
class ReportController {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(DateRange.ZONE);
    private final ReportService reports;

    ReportController(ReportService reports) { this.reports = reports; }

    @GetMapping("/api/dashboard")
    UserDashboard dashboard(@AuthenticationPrincipal AppPrincipal me) {
        return reports.userDashboard(me.id());
    }

    @GetMapping("/api/admin/stats")
    AdminStats stats() {
        return reports.adminStats();
    }

    @GetMapping("/api/reports/payments")
    PaymentReport myPayments(@AuthenticationPrincipal AppPrincipal me,
                             @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return reports.paymentReport(me.id(), from, to);
    }

    @GetMapping("/api/reports/payments.csv")
    ResponseEntity<byte[]> myPaymentsCsv(@AuthenticationPrincipal AppPrincipal me,
                                         @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return Csv.download("payments.csv", paymentsCsv(reports.paymentsFor(me.id(), from, to), false));
    }

    @GetMapping("/api/reports/statement.csv")
    ResponseEntity<byte[]> myStatementCsv(@AuthenticationPrincipal AppPrincipal me,
                                          @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return Csv.download("statement.csv", journalCsv(reports.journalLines(reports.walletId(me.id()), from, to)));
    }

    @GetMapping("/api/admin/reports/payments")
    PaymentReport allPayments(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                              @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return reports.paymentReport(null, from, to);
    }

    @GetMapping("/api/admin/reports/payments.csv")
    ResponseEntity<byte[]> allPaymentsCsv(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return Csv.download("payments-all.csv", paymentsCsv(reports.paymentsFor(null, from, to), true));
    }

    @GetMapping("/api/admin/reports/journal.csv")
    ResponseEntity<byte[]> journalCsvDownload(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return Csv.download("journal.csv", journalCsv(reports.journalLines(null, from, to)));
    }

    @GetMapping("/api/admin/reports/balances")
    BalanceReport balances(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                           @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return reports.balances(from, to);
    }

    @GetMapping("/api/admin/reports/balances.csv")
    ResponseEntity<byte[]> balancesCsv(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        var rows = reports.balances(from, to).accounts().stream()
            .map(r -> List.<Object>of(r.code(), r.name(), r.type(), r.openingBalance(), r.debits(), r.credits(), r.closingBalance()))
            .map(l -> (List<?>) l).toList();
        return Csv.download("balances.csv", Csv.write(
            List.of("account", "name", "type", "opening_balance", "debits", "credits", "closing_balance"), rows));
    }

    @GetMapping("/api/admin/reports/reconciliation")
    ReconciliationReport reconciliation(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return reports.reconciliationReport(from, to);
    }

    @GetMapping("/api/admin/reports/reconciliation.csv")
    ResponseEntity<byte[]> reconciliationCsv(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                             @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        var rows = reports.reconciliationRecords(from, to).stream()
            .map(ReportController::recordRow).toList();
        return Csv.download("reconciliation.csv", Csv.write(List.of("run", "line", "reference", "reported_amount",
            "expected_amount", "outcome", "message", "review_status", "review_note", "created_at"), rows));
    }

    private static List<?> recordRow(ReconciliationRecord r) {
        return java.util.Arrays.asList(r.getRun().getId(), r.getLineNumber(), r.getReference(), r.getReportedAmount(),
            r.getExpectedAmount(), r.getOutcome(), r.getMessage(), r.getReviewStatus(), r.getReviewNote(),
            TIME.format(r.getCreatedAt()));
    }

    private static String paymentsCsv(List<Payment> payments, boolean includeUser) {
        var header = new java.util.ArrayList<>(List.of("reference", "created_at", "payee_name", "payee_account",
            "amount", "currency", "status", "settled_amount", "settled_at", "description"));
        if (includeUser) header.add(1, "user_id");
        var rows = payments.stream().map(p -> {
            var row = new java.util.ArrayList<Object>(java.util.Arrays.asList(p.getReference(), TIME.format(p.getCreatedAt()),
                p.getPayeeName(), p.getPayeeAccount(), p.getAmount(), p.getCurrency(), p.getStatus(),
                p.getSettledAmount(), p.getSettledAt() == null ? null : TIME.format(p.getSettledAt()), p.getDescription()));
            if (includeUser) row.add(1, p.getUserId());
            return (List<Object>) row;
        }).toList();
        return Csv.write(header, rows);
    }

    private static String journalCsv(List<JournalLine> lines) {
        var rows = lines.stream().map(l -> java.util.Arrays.<Object>asList(l.getEntry().getId(),
            TIME.format(l.getCreatedAt()), l.getEntry().getEntryType(), l.getEntry().getSourceReference(),
            l.getAccount().getCode(), l.getDirection(), l.getAmount(), l.getBalanceAfter(), l.getEntry().getDescription()))
            .toList();
        return Csv.write(List.of("entry_id", "created_at", "type", "reference", "account", "direction", "amount",
            "balance_after", "description"), rows);
    }

}
