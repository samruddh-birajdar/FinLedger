package com.finledger.payment;

import com.finledger.common.Money;
import com.finledger.ledger.LedgerDtos.EntryView;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class PaymentDtos {
    private PaymentDtos() {}

    public record CreatePaymentRequest(
        @NotBlank(message = "Enter the payee name") @Size(max = 100) String payeeName,
        @NotBlank(message = "Enter the payee account number")
        @Pattern(regexp = "[A-Za-z0-9]{6,34}", message = "Use 6 to 34 letters or digits") String payeeAccount,
        @NotNull(message = "Enter an amount")
        @DecimalMin(value = Money.MIN_TEXT, message = "Amount must be at least ₹0.01")
        @DecimalMax(value = Money.MAX_TEXT, message = "Amount cannot exceed ₹1,00,00,000")
        @Digits(integer = 8, fraction = 2, message = "Use at most two decimal places") BigDecimal amount,
        @Size(max = 200) String description) {}

    public record PaymentView(Long id, String reference, Long userId, String payeeName, String payeeAccount,
                              BigDecimal amount, String currency, String description, PaymentStatus status,
                              String failureReason, BigDecimal settledAmount, Instant settledAt,
                              Instant createdAt, Instant updatedAt) {
        public static PaymentView of(Payment p) {
            return new PaymentView(p.getId(), p.getReference(), p.getUserId(), p.getPayeeName(), p.getPayeeAccount(),
                p.getAmount(), p.getCurrency(), p.getDescription(), p.getStatus(), p.getFailureReason(),
                p.getSettledAmount(), p.getSettledAt(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    /** Reconciliation outcome for this payment, as shown on the payment detail page. */
    public record ReconciliationNote(Long runId, String outcome, BigDecimal reportedAmount, String message,
                                     String reviewStatus, Instant createdAt) {}

    public record PaymentDetail(PaymentView payment, String ownerEmail, List<EntryView> ledgerEntries,
                                List<ReconciliationNote> reconciliation) {}
}
