package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finledger.common.ApiException;
import com.finledger.ledger.Account;
import com.finledger.ledger.Direction;
import com.finledger.ledger.LedgerDtos.DepositRequest;
import com.finledger.ledger.LedgerQueryService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Double-entry rules, enforced both by the service and by PostgreSQL itself. */
class LedgerTest extends IntegrationTest {
    @Autowired LedgerQueryService queries;

    private List<Map<String, Object>> linesFor(String reference) {
        return jdbc.queryForList("""
            select a.code, l.direction, l.amount, l.balance_after from journal_lines l
            join journal_entries e on e.id = l.entry_id join accounts a on a.id = l.account_id
            where e.source_reference = ? order by l.id""", reference);
    }

    @Test
    void depositDebitsBankAndCreditsWallet() {
        var admin = newAdmin();
        var user = newUser();
        var result = deposits.deposit(admin, key(), new DepositRequest(user.id(), new BigDecimal("2500.50"), null));
        assertThat(walletBalance(user)).isEqualByComparingTo("2500.50");
        var lines = linesFor(result.deposit().reference());
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).containsEntry("code", Account.BANK).containsEntry("direction", "DEBIT");
        assertThat(lines.get(1)).containsEntry("code", "WALLET-" + user.id()).containsEntry("direction", "CREDIT");
        assertThat((BigDecimal) lines.get(1).get("balance_after")).isEqualByComparingTo("2500.50");
    }

    @Test
    void depositIsIdempotent() {
        var admin = newAdmin();
        var user = newUser();
        String key = key();
        var request = new DepositRequest(user.id(), new BigDecimal("100"), "x");
        var first = deposits.deposit(admin, key, request);
        var second = deposits.deposit(admin, key, request);
        assertThat(second.replayed()).isTrue();
        assertThat(second.deposit().reference()).isEqualTo(first.deposit().reference());
        assertThat(walletBalance(user)).isEqualByComparingTo("100");
        assertThatThrownBy(() -> deposits.deposit(admin, key, new DepositRequest(user.id(), new BigDecimal("200"), "x")))
            .isInstanceOf(ApiException.class).hasMessageContaining("different deposit");
    }

    @Test
    void paymentDebitsWalletAndCreditsClearingWithEqualTotals() {
        var user = fundedUser("1000");
        var p = payments.create(user, key(), payment("250.25")).payment();
        var lines = linesFor(p.getReference());
        assertThat(lines).extracting(l -> l.get("code") + ":" + l.get("direction"))
            .containsExactly("WALLET-" + user.id() + ":DEBIT", Account.CLEARING + ":CREDIT");
        assertThat(lines).allSatisfy(l -> assertThat((BigDecimal) l.get("amount")).isEqualByComparingTo("250.25"));
        assertThat(walletBalance(user)).isEqualByComparingTo("749.75");
    }

    @Test
    void integrityCheckFindsTheLedgerConsistent() {
        var user = fundedUser("500");
        payments.create(user, key(), payment("120"));
        var report = queries.integrity();
        assertThat(report.consistent()).isTrue();
        assertThat(report.totalDebits()).isEqualByComparingTo(report.totalCredits());
        assertThat(report.totalAssets()).isEqualByComparingTo(report.totalLiabilities());
        assertThat(report.accountMismatches()).isEmpty();
        assertThat(report.unbalancedEntries()).isEmpty();
    }

    @Test
    void databaseRejectsAnUnbalancedJournalEntry() {
        Long bank = ledger.systemAccount(Account.BANK).getId();
        Long clearing = ledger.systemAccount(Account.CLEARING).getId();
        assertThatThrownBy(() -> tx.executeWithoutResult(t -> {
            Long entry = jdbc.queryForObject("""
                insert into journal_entries (entry_type, source_id, source_reference, description)
                values ('DEPOSIT', -1, 'TEST', 'unbalanced') returning id""", Long.class);
            jdbc.update("insert into journal_lines (entry_id, account_id, direction, amount, balance_after) values (?, ?, 'DEBIT', 10, 10)", entry, bank);
            jdbc.update("insert into journal_lines (entry_id, account_id, direction, amount, balance_after) values (?, ?, 'CREDIT', 9, 9)", entry, clearing);
        })).rootCause().hasMessageContaining("is unbalanced");
        assertThat(jdbc.queryForObject("select count(*) from journal_entries where source_reference = 'TEST'", Integer.class)).isZero();
    }

    @Test
    void journalIsAppendOnly() {
        var user = fundedUser("100");
        assertThatThrownBy(() -> jdbc.update("update journal_lines set amount = amount + 1 where account_id = ?",
            ledger.walletOf(user.id()).getId())).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from journal_entries where source_reference like 'DEP-%'"))
            .hasMessageContaining("append-only");
    }

    @Test
    void databaseRejectsNegativeBalances() {
        var user = newUser();
        assertThatThrownBy(() -> jdbc.update("update accounts set balance = -1 where owner_id = ?", user.id()))
            .hasMessageContaining("ck_accounts_balance_non_negative");
    }

    @Test
    void directionEffectFollowsAccountType() {
        // ASSET increases with a debit; LIABILITY increases with a credit.
        var user = fundedUser("10");
        var statement = queries.statement(ledger.walletOf(user.id()).getId(), com.finledger.common.DateRange.of(null, null), 0, 10);
        assertThat(statement.content()).singleElement().satisfies(l -> {
            assertThat(l.direction()).isEqualTo(Direction.CREDIT);
            assertThat(l.balanceAfter()).isEqualByComparingTo("10");
        });
    }
}
