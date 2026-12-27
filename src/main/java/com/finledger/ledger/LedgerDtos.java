package com.finledger.ledger;

import com.finledger.common.Money;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class LedgerDtos {
    private LedgerDtos() {}

    public record AccountView(Long id, String code, String name, AccountType type, Long ownerId, BigDecimal balance,
                              String currency) {
        public static AccountView of(Account a) {
            return new AccountView(a.getId(), a.getCode(), a.getName(), a.getType(), a.getOwnerId(), a.getBalance(), a.getCurrency());
        }
    }

    /** A line on one account, with the entry it belongs to: a bank-statement style row. */
    public record StatementLine(Long lineId, Long entryId, Instant createdAt, EntryType entryType, String reference,
                                String description, Direction direction, BigDecimal amount, BigDecimal balanceAfter) {
        public static StatementLine of(JournalLine l) {
            var e = l.getEntry();
            return new StatementLine(l.getId(), e.getId(), l.getCreatedAt(), e.getEntryType(), e.getSourceReference(),
                e.getDescription(), l.getDirection(), l.getAmount(), l.getBalanceAfter());
        }
    }

    public record LineView(String accountCode, String accountName, Direction direction, BigDecimal amount, BigDecimal balanceAfter) {
        public static LineView of(JournalLine l) {
            return new LineView(l.getAccount().getCode(), l.getAccount().getName(), l.getDirection(), l.getAmount(), l.getBalanceAfter());
        }
    }

    public record EntryView(Long id, EntryType entryType, String reference, String description, Instant createdAt,
                            List<LineView> lines) {}

    public record DepositRequest(
        @NotNull Long userId,
        @NotNull @DecimalMin(Money.MIN_TEXT) @DecimalMax(Money.MAX_TEXT) @Digits(integer = 8, fraction = 2) BigDecimal amount,
        @Size(max = 200) String note) {}

    public record DepositView(Long id, String reference, String accountCode, BigDecimal amount, String note,
                              Instant createdAt, BigDecimal walletBalance) {}

    public record AccountMismatch(String accountCode, BigDecimal storedBalance, BigDecimal ledgerBalance) {}

    /** Result of the ledger self-check shown on the admin dashboard. */
    public record IntegrityReport(boolean consistent, BigDecimal totalDebits, BigDecimal totalCredits,
                                  BigDecimal totalAssets, BigDecimal totalLiabilities, List<Long> unbalancedEntries,
                                  List<AccountMismatch> accountMismatches, Instant checkedAt) {}
}
