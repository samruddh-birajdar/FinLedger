package com.finledger.ledger;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

/** One debit or one credit. balanceAfter is the account balance immediately after this line (a running balance). */
@Entity
@Immutable
@Table(name = "journal_lines")
public class JournalLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "entry_id")
    private JournalEntry entry;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "account_id")
    private Account account;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 6)
    private Direction direction;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected JournalLine() {}

    JournalLine(JournalEntry entry, Account account, Direction direction, BigDecimal amount, BigDecimal balanceAfter) {
        this.entry = entry;
        this.account = account;
        this.direction = direction;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.createdAt = entry.getCreatedAt();
    }

    public Long getId() { return id; }
    public JournalEntry getEntry() { return entry; }
    public Account getAccount() { return account; }
    public Direction getDirection() { return direction; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public Instant getCreatedAt() { return createdAt; }
}
