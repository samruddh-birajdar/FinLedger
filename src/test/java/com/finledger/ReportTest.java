package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finledger.common.DateRange;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Dashboards, reports, date filters and CSV exports. */
class ReportTest extends IntegrationTest {
    private final String today = LocalDate.now(DateRange.ZONE).toString();

    @Test
    void userDashboardAndPaymentReport() throws Exception {
        var user = fundedUser("1000");
        payments.create(user, key(), payment("100"));
        payments.create(user, key(), payment("5000")); // fails: insufficient funds
        mvc.perform(get("/api/dashboard").with(as(user)))
            .andExpect(jsonPath("$.account.balance").value(900.0))
            .andExpect(jsonPath("$.paidThisMonth").value(100.0))
            .andExpect(jsonPath("$.recent.length()").value(2));
        mvc.perform(get("/api/reports/payments?from=" + today + "&to=" + today).with(as(user)))
            .andExpect(jsonPath("$.totalCount").value(2))
            .andExpect(jsonPath("$.byStatus[?(@.status == 'FAILED')].count").value(1))
            .andExpect(jsonPath("$.daily[0].date").value(today));
        mvc.perform(get("/api/reports/payments?from=2001-01-01&to=2001-01-31").with(as(user)))
            .andExpect(jsonPath("$.totalCount").value(0));
    }

    @Test
    void csvExportsAreScopedToTheUser() throws Exception {
        var user = fundedUser("1000");
        var other = fundedUser("1000");
        var mine = payments.create(user, key(), payment("12.34")).payment();
        var theirs = payments.create(other, key(), payment("56.78")).payment();
        String csv = mvc.perform(get("/api/reports/payments.csv").with(as(user)))
            .andExpect(status().isOk()).andExpect(header().string("Content-Disposition", "attachment; filename=\"payments.csv\""))
            .andReturn().getResponse().getContentAsString();
        assertThat(csv).startsWith("\"reference\",\"created_at\"").contains(mine.getReference()).doesNotContain(theirs.getReference());
        String statement = mvc.perform(get("/api/reports/statement.csv").with(as(user)))
            .andReturn().getResponse().getContentAsString();
        assertThat(statement).contains("\"DEPOSIT\"").contains("\"PAYMENT\"").contains("\"12.34\"");
    }

    @Test
    void balanceReportReconcilesOpeningAndClosing() throws Exception {
        var admin = newAdmin();
        var user = newUser();
        fund(admin, user, "800");
        payments.create(user, key(), payment("300"));
        String wallet = "WALLET-" + user.id();
        mvc.perform(get("/api/admin/reports/balances?from=" + today + "&to=" + today).with(as(admin)))
            .andExpect(jsonPath("$.accounts[?(@.code == '" + wallet + "')].openingBalance").value(0.0))
            .andExpect(jsonPath("$.accounts[?(@.code == '" + wallet + "')].credits").value(800.0))
            .andExpect(jsonPath("$.accounts[?(@.code == '" + wallet + "')].debits").value(300.0))
            .andExpect(jsonPath("$.accounts[?(@.code == '" + wallet + "')].closingBalance").value(500.0));
        // A period that ended yesterday: the wallet had nothing yet.
        String yesterday = LocalDate.now(DateRange.ZONE).minusDays(1).toString();
        mvc.perform(get("/api/admin/reports/balances?to=" + yesterday).with(as(admin)))
            .andExpect(jsonPath("$.accounts[?(@.code == '" + wallet + "')].closingBalance").value(0.0));
        String csv = mvc.perform(get("/api/admin/reports/balances.csv").with(as(admin))).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("\"" + wallet + "\"");
    }

    @Test
    void adminStatsAndReconciliationReport() throws Exception {
        var admin = newAdmin();
        mvc.perform(get("/api/admin/stats").with(as(admin)))
            .andExpect(jsonPath("$.users").isNumber())
            .andExpect(jsonPath("$.paymentsByStatus.length()").value(4))
            .andExpect(jsonPath("$.ledgerConsistent").value(true));
        mvc.perform(get("/api/admin/reports/reconciliation?from=" + today).with(as(admin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.openExceptions").isNumber());
        mvc.perform(get("/api/admin/reports/reconciliation.csv").with(as(admin))).andExpect(status().isOk());
        mvc.perform(get("/api/admin/reports/journal.csv").with(as(admin))).andExpect(status().isOk());
    }
}
