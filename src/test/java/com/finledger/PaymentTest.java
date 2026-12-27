package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finledger.common.ApiException;
import com.finledger.payment.PaymentStatus;
import com.finledger.security.AppPrincipal;
import java.math.BigDecimal;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Payment creation, idempotency, insufficient funds, concurrency, rollback and cancellation. */
class PaymentTest extends IntegrationTest {

    private int postings(String reference) {
        return jdbc.queryForObject("""
            select count(*) from journal_lines l join journal_entries e on e.id = l.entry_id
            where e.source_reference = ?""", Integer.class, reference);
    }

    private int paymentCount(AppPrincipal user) {
        return jdbc.queryForObject("select count(*) from payments where user_id = ?", Integer.class, user.id());
    }

    @Test
    void createPaymentOverHttp() throws Exception {
        var user = fundedUser("5000");
        mvc.perform(post("/api/payments").with(as(user)).header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payeeName\":\"Atlas Logistics\",\"payeeAccount\":\"hdfc0001234\",\"amount\":1200.50,\"description\":\"Freight\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PROCESSING"))
            .andExpect(jsonPath("$.reference").value(org.hamcrest.Matchers.startsWith("PAY-")))
            .andExpect(jsonPath("$.payeeAccount").value("HDFC0001234"))
            .andExpect(header().string("Idempotent-Replayed", "false"));
        assertThat(walletBalance(user)).isEqualByComparingTo("3799.50");
        mvc.perform(get("/api/payments?status=PROCESSING&q=atlas").with(as(user)))
            .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void invalidInputIsRejectedWithFieldMessages() throws Exception {
        var user = fundedUser("100");
        mvc.perform(post("/api/payments").with(as(user)).header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payeeName\":\"\",\"payeeAccount\":\"x\",\"amount\":-5}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fields.payeeName").exists())
            .andExpect(jsonPath("$.fields.payeeAccount").exists())
            .andExpect(jsonPath("$.fields.amount").exists());
        mvc.perform(post("/api/payments").with(as(user)).header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payeeName\":\"A\",\"payeeAccount\":\"ACC123456\",\"amount\":10.555}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/payments").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payeeName\":\"A\",\"payeeAccount\":\"ACC123456\",\"amount\":10}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Missing required header Idempotency-Key"));
        assertThat(paymentCount(user)).isZero();
    }

    @Test
    void replayWithTheSameKeyReturnsTheSamePaymentAndPostsOnce() throws Exception {
        var user = fundedUser("1000");
        String key = key();
        var first = payments.create(user, key, payment("300"));
        var replay = payments.create(user, key, payment("300"));
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.payment().getId()).isEqualTo(first.payment().getId());
        assertThat(postings(first.payment().getReference())).isEqualTo(2);
        assertThat(walletBalance(user)).isEqualByComparingTo("700");

        mvc.perform(post("/api/payments").with(as(user)).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payeeName\":\"Acme Supplies\",\"payeeAccount\":\"ACC123456\",\"amount\":300,\"description\":\"Invoice\"}"))
            .andExpect(status().isOk()).andExpect(header().string("Idempotent-Replayed", "true"))
            .andExpect(jsonPath("$.reference").value(first.payment().getReference()));
    }

    @Test
    void sameKeyWithDifferentDetailsIsAConflict() {
        var user = fundedUser("1000");
        String key = key();
        payments.create(user, key, payment("300"));
        assertThatThrownBy(() -> payments.create(user, key, payment("301")))
            .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).code()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(paymentCount(user)).isEqualTo(1);
    }

    @Test
    void concurrentRetriesCreateExactlyOnePayment() throws Exception {
        var user = fundedUser("1000");
        String key = key();
        try (var pool = Executors.newFixedThreadPool(10)) {
            var tasks = IntStream.range(0, 40).mapToObj(i -> pool.submit(() -> payments.create(user, key, payment("42")))).toList();
            for (Future<?> t : tasks) t.get();
        }
        assertThat(paymentCount(user)).isEqualTo(1);
        assertThat(walletBalance(user)).isEqualByComparingTo("958");
        String reference = jdbc.queryForObject("select reference from payments where user_id = ?", String.class, user.id());
        assertThat(postings(reference)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where event_id = ?", Integer.class,
            reference + ":PAYMENT_CREATED")).isEqualTo(1);
    }

    @Test
    void insufficientBalanceIsRecordedAsFailedWithoutPosting() throws Exception {
        var user = fundedUser("100");
        var result = payments.create(user, key(), payment("100.01"));
        assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(result.payment().getFailureReason()).isEqualTo("Insufficient funds");
        assertThat(postings(result.payment().getReference())).isZero();
        assertThat(walletBalance(user)).isEqualByComparingTo("100");

        mvc.perform(post("/api/payments").with(as(user)).header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payeeName\":\"A\",\"payeeAccount\":\"ACC123456\",\"amount\":500}"))
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void concurrentPaymentsCannotOverdraw() {
        var user = fundedUser("10000000");
        long successes = IntStream.range(0, 8).parallel()
            .filter(i -> payments.create(user, key(), payment("6000000")).payment().getStatus() == PaymentStatus.PROCESSING)
            .count();
        assertThat(successes).isEqualTo(1);
        assertThat(walletBalance(user)).isEqualByComparingTo("4000000");
    }

    @Test
    void rolledBackTransactionLeavesNoTrace() {
        var user = fundedUser("1000");
        tx.executeWithoutResult(t -> {
            payments.create(user, key(), payment("33"));
            t.setRollbackOnly();
        });
        assertThat(walletBalance(user)).isEqualByComparingTo("1000");
        assertThat(paymentCount(user)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from journal_lines where account_id = ?", Integer.class,
            ledger.walletOf(user.id()).getId())).isEqualTo(1); // only the deposit
    }

    @Test
    void cancelReversesThePaymentOnceOnly() throws Exception {
        var user = fundedUser("1000");
        var p = payments.create(user, key(), payment("400")).payment();
        mvc.perform(post("/api/payments/" + p.getId() + "/cancel").with(as(user)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(walletBalance(user)).isEqualByComparingTo("1000");
        assertThat(postings(p.getReference())).isEqualTo(4);
        mvc.perform(post("/api/payments/" + p.getId() + "/cancel").with(as(user)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_PAYMENT_STATE"));
        assertThat(postings(p.getReference())).isEqualTo(4);
    }

    @Test
    void searchFiltersByStatusAmountAndDate() throws Exception {
        var user = fundedUser("5000");
        payments.create(user, key(), payment("10"));
        payments.create(user, key(), payment("2000"));
        var cancelled = payments.create(user, key(), payment("30")).payment();
        payments.cancel(user, cancelled.getId());
        String today = java.time.LocalDate.now(com.finledger.common.DateRange.ZONE).toString();
        mvc.perform(get("/api/payments").with(as(user))).andExpect(jsonPath("$.totalElements").value(3));
        mvc.perform(get("/api/payments?status=CANCELLED").with(as(user))).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/payments?minAmount=1000").with(as(user))).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/payments?from=" + today + "&to=" + today + "&sort=amount&dir=asc").with(as(user)))
            .andExpect(jsonPath("$.content[0].amount").value(10.0));
        mvc.perform(get("/api/payments?from=2000-01-01&to=2000-01-02").with(as(user))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/payments?from=2026-02-02&to=2026-01-01").with(as(user))).andExpect(status().isBadRequest());
    }

    @Test
    void paymentDetailShowsItsLedgerEntries() throws Exception {
        var user = fundedUser("1000");
        var p = payments.create(user, key(), payment("75")).payment();
        mvc.perform(get("/api/payments/" + p.getId()).with(as(user)))
            .andExpect(jsonPath("$.payment.reference").value(p.getReference()))
            .andExpect(jsonPath("$.ledgerEntries[0].entryType").value("PAYMENT"))
            .andExpect(jsonPath("$.ledgerEntries[0].lines.length()").value(2));
        assertThat(new BigDecimal("75")).isEqualByComparingTo(p.getAmount());
    }
}
