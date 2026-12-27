package com.finledger.payment;

import com.finledger.common.ApiException;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payments")
public class Payment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 30)
    private String reference;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;
    @Column(name = "payee_name", nullable = false, length = 100)
    private String payeeName;
    @Column(name = "payee_account", nullable = false, length = 34)
    private String payeeAccount;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(nullable = false, length = 3)
    private String currency = "INR";
    @Column(length = 200)
    private String description;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private PaymentStatus status;
    @Column(name = "failure_reason", length = 200)
    private String failureReason;
    @Column(name = "settled_amount", precision = 19, scale = 2)
    private BigDecimal settledAmount;
    @Column(name = "settled_at")
    private Instant settledAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
    @Version
    private long version;

    protected Payment() {}

    Payment(String reference, Long userId, String idempotencyKey, String payeeName, String payeeAccount,
            BigDecimal amount, String description) {
        this.reference = reference;
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.payeeName = payeeName;
        this.payeeAccount = payeeAccount;
        this.amount = amount;
        this.description = description;
        this.status = PaymentStatus.PROCESSING;
    }

    void fail(String reason) {
        status = PaymentStatus.FAILED;
        failureReason = reason;
        updatedAt = Instant.now();
    }

    void cancel() {
        requireProcessing("cancelled");
        status = PaymentStatus.CANCELLED;
        updatedAt = Instant.now();
    }

    void settle(BigDecimal settled, Instant at) {
        requireProcessing("settled");
        status = PaymentStatus.SETTLED;
        settledAmount = settled;
        settledAt = at;
        updatedAt = Instant.now();
    }

    private void requireProcessing(String action) {
        if (status != PaymentStatus.PROCESSING) {
            throw ApiException.conflict("INVALID_PAYMENT_STATE",
                "Payment " + reference + " is " + status + " and cannot be " + action);
        }
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Long getUserId() { return userId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayeeName() { return payeeName; }
    public String getPayeeAccount() { return payeeAccount; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getDescription() { return description; }
    public PaymentStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public BigDecimal getSettledAmount() { return settledAmount; }
    public Instant getSettledAt() { return settledAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
