package com.finledger.ledger;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

/** Funds an administrator credited to a customer wallet (for example after an incoming bank transfer). */
@Entity
@Table(name = "deposits")
public class Deposit {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 30)
    private String reference;
    @Column(name = "account_id", nullable = false)
    private Long accountId;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(length = 200)
    private String note;
    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Deposit() {}

    Deposit(String reference, Long accountId, BigDecimal amount, String note, String idempotencyKey, Long createdBy) {
        this.reference = reference;
        this.accountId = accountId;
        this.amount = amount;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.createdBy = createdBy;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Long getAccountId() { return accountId; }
    public BigDecimal getAmount() { return amount; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
}
