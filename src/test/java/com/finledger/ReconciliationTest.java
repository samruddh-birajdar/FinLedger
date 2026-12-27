package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finledger.ledger.Account;
import com.finledger.payment.Payment;
import com.finledger.payment.PaymentStatus;
import com.finledger.security.AppPrincipal;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Settlement file upload, matching, exceptions, review and safe reprocessing — end to end over HTTP. */
class ReconciliationTest extends IntegrationTest {

    private ResultActions upload(AppPrincipal admin, String csv, boolean reprocess) throws Exception {
        return mvc.perform(multipart("/api/admin/reconciliation/runs")
            .file(new MockMultipartFile("file", "settlement.csv", "text/csv", csv.getBytes()))
            .param("reprocess", String.valueOf(reprocess)).with(as(admin)));
    }

    private Map<String, Object> record(long runId, String reference) {
        return jdbc.queryForMap("select * from reconciliation_records where run_id = ? and reference = ? order by id limit 1", runId, reference);
    }

    private long runId(ResultActions result) throws Exception {
        return ((Number) com.jayway.jsonpath.JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private Payment pay(AppPrincipal user, String amount) {
        return payments.create(user, key(), payment(amount)).payment();
    }

    private int settlementEntries(String reference) {
        return jdbc.queryForObject("select count(*) from journal_entries where entry_type = 'SETTLEMENT' and source_reference = ?",
            Integer.class, reference);
    }

    @Test
    void matchesMismatchesAndReportsMissingRecords() throws Exception {
        var admin = newAdmin();
        var user = fundedUser("10000");
        var matched = pay(user, "1000");
        var mismatched = pay(user, "2000");
        var missing = pay(user, "500");
        var cancelled = pay(user, "300");
        payments.cancel(user, cancelled.getId());
        BigDecimal bankBefore = ledger.systemAccount(Account.BANK).getBalance();

        // A nonce row keeps each test's file unique, because identical files are refused as duplicates.
        String csv = "reference,amount,settlement_date\n"
            + matched.getReference() + ",1000.00,\n"
            + mismatched.getReference() + ",1950,\n"
            + "PAY-UNKNOWN-" + System.nanoTime() + ",10,\n"
            + matched.getReference() + ",1000,\n"
            + "BAD REF,10,\n"
            + cancelled.getReference() + ",300,\n";
        var result = upload(admin, csv, false).andExpect(status().isCreated())
            .andExpect(jsonPath("$.totalRows").value(6))
            .andExpect(jsonPath("$.matched").value(1))
            .andExpect(jsonPath("$.mismatched").value(1))
            .andExpect(jsonPath("$.notFound").value(1))
            .andExpect(jsonPath("$.duplicates").value(1))
            .andExpect(jsonPath("$.invalid").value(1))
            .andExpect(jsonPath("$.invalidState").value(1));
        long run = runId(result);

        assertThat(record(run, matched.getReference())).containsEntry("outcome", "MATCHED").containsEntry("review_status", "NOT_REQUIRED");
        assertThat(record(run, mismatched.getReference())).containsEntry("outcome", "AMOUNT_MISMATCH").containsEntry("review_status", "OPEN");
        assertThat(record(run, missing.getReference())).containsEntry("outcome", "MISSING_IN_FILE");
        assertThat(record(run, cancelled.getReference())).containsEntry("outcome", "INVALID_STATE");

        // Only the matched payment settled: Dr clearing, Cr bank.
        assertThat(jdbc.queryForObject("select status from payments where id = ?", String.class, matched.getId())).isEqualTo("SETTLED");
        assertThat(jdbc.queryForObject("select status from payments where id = ?", String.class, mismatched.getId())).isEqualTo("PROCESSING");
        assertThat(settlementEntries(matched.getReference())).isEqualTo(1);
        assertThat(settlementEntries(mismatched.getReference())).isZero();
        assertThat(ledger.systemAccount(Account.BANK).getBalance()).isEqualByComparingTo(bankBefore.subtract(new BigDecimal("1000")));
    }

    @Test
    void duplicateFileIsRefusedAndReprocessingNeverPostsTwice() throws Exception {
        var admin = newAdmin();
        var user = fundedUser("5000");
        var a = pay(user, "100");
        var b = pay(user, "200");
        String csv = "reference,amount\n" + a.getReference() + ",100\n" + b.getReference() + ",250\n";

        long first = runId(upload(admin, csv, false).andExpect(status().isCreated()).andExpect(jsonPath("$.matched").value(1)));
        upload(admin, csv, false).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_FILE"))
            .andExpect(jsonPath("$.details.runId").value(first));

        var second = upload(admin, csv, true).andExpect(status().isCreated())
            .andExpect(jsonPath("$.matched").value(0))
            .andExpect(jsonPath("$.alreadySettled").value(1))
            .andExpect(jsonPath("$.mismatched").value(1))
            .andExpect(jsonPath("$.reprocessOf").value(first));
        assertThat(record(runId(second), a.getReference())).containsEntry("outcome", "ALREADY_SETTLED");
        assertThat(settlementEntries(a.getReference())).isEqualTo(1);
    }

    @Test
    void correctedFileSettlesThePreviouslyMismatchedPayment() throws Exception {
        var admin = newAdmin();
        var user = fundedUser("5000");
        var p = pay(user, "750");
        upload(admin, "reference,amount\n" + p.getReference() + ",700\n", false).andExpect(jsonPath("$.mismatched").value(1));
        upload(admin, "reference,amount\n" + p.getReference() + ",750\n", false).andExpect(jsonPath("$.matched").value(1));
        assertThat(jdbc.queryForObject("select status from payments where id = ?", String.class, p.getId()))
            .isEqualTo(PaymentStatus.SETTLED.name());
        assertThat(settlementEntries(p.getReference())).isEqualTo(1);
    }

    @Test
    void settledPaymentCannotBeCancelled() throws Exception {
        var admin = newAdmin();
        var user = fundedUser("5000");
        var p = pay(user, "60");
        upload(admin, "reference,amount\n" + p.getReference() + ",60\n", false).andExpect(jsonPath("$.matched").value(1));
        mvc.perform(post("/api/payments/" + p.getId() + "/cancel").with(as(user))).andExpect(status().isConflict());
    }

    @Test
    void invalidFilesAreRejectedWithoutSideEffects() throws Exception {
        var admin = newAdmin();
        long runsBefore = jdbc.queryForObject("select count(*) from reconciliation_runs", Long.class);
        upload(admin, "wrong,header\nPAY-1,1\n", false).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_HEADER"));
        mvc.perform(multipart("/api/admin/reconciliation/runs")
                .file(new MockMultipartFile("file", "report.exe", "application/octet-stream", new byte[] {1, 2}))
                .with(as(admin)))
            .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select count(*) from reconciliation_runs", Long.class)).isEqualTo(runsBefore);
    }

    @Test
    void exceptionsCanBeReviewedAndResolved() throws Exception {
        var admin = newAdmin();
        var user = fundedUser("5000");
        var p = pay(user, "90");
        long run = runId(upload(admin, "reference,amount\n" + p.getReference() + ",95\n", false));
        long recordId = ((Number) record(run, p.getReference()).get("id")).longValue();

        mvc.perform(get("/api/admin/reconciliation/records?runId=" + run + "&review=OPEN").with(as(admin)))
            .andExpect(jsonPath("$.content[?(@.id == " + recordId + ")]").exists());
        mvc.perform(post("/api/admin/reconciliation/records/" + recordId + "/resolve").with(as(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/reconciliation/records/" + recordId + "/resolve").with(as(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Bank fee of 5 confirmed by bank\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.reviewStatus").value("RESOLVED"));
        mvc.perform(post("/api/admin/reconciliation/records/" + recordId + "/resolve").with(as(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"again\"}"))
            .andExpect(status().isConflict());
        mvc.perform(get("/api/payments/" + p.getId()).with(as(user)))
            .andExpect(jsonPath("$.reconciliation[0].outcome").value("AMOUNT_MISMATCH"))
            .andExpect(jsonPath("$.reconciliation[0].reviewStatus").value("RESOLVED"));
    }

    @Test
    void ledgerStaysConsistentAfterReconciliation() throws Exception {
        var admin = newAdmin();
        var user = fundedUser("5000");
        var p = pay(user, "10");
        upload(admin, "reference,amount\n" + p.getReference() + ",10\n", false);
        mvc.perform(get("/api/admin/ledger/integrity").with(as(admin)))
            .andExpect(jsonPath("$.consistent").value(true))
            .andExpect(jsonPath("$.accountMismatches.length()").value(0));
        List<Map<String, Object>> lines = jdbc.queryForList("""
            select a.code, l.direction from journal_lines l join journal_entries e on e.id = l.entry_id
            join accounts a on a.id = l.account_id where e.entry_type = 'SETTLEMENT' and e.source_reference = ? order by l.id""",
            p.getReference());
        assertThat(lines).extracting(l -> l.get("code") + ":" + l.get("direction"))
            .containsExactly(Account.CLEARING + ":DEBIT", Account.BANK + ":CREDIT");
    }
}
