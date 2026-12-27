package com.finledger.ledger;

import com.finledger.common.ApiException;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.http.HttpStatus;

@Entity
@Table(name = "accounts")
public class Account {
    public static final String BANK = "SYS-BANK";
    public static final String CLEARING = "SYS-CLEARING";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 40)
    private String code;
    @Column(nullable = false, length = 100)
    private String name;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private AccountType type;
    @Column(name = "owner_id")
    private Long ownerId;
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO.setScale(2);
    @Column(nullable = false, length = 3)
    private String currency = "INR";
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    @Version
    private long version;

    protected Account() {}

    Account(String code, String name, AccountType type, Long ownerId) {
        this.code = code;
        this.name = name;
        this.type = type;
        this.ownerId = ownerId;
    }

    /** The signed change a posting makes to this account's balance in its normal direction. */
    BigDecimal effectOf(Direction direction, BigDecimal amount) {
        boolean increases = (type == AccountType.ASSET) == (direction == Direction.DEBIT);
        return increases ? amount : amount.negate();
    }

    /** Applies one journal line. Refuses to let any balance go below zero (no overdrafts). */
    BigDecimal apply(Direction direction, BigDecimal amount) {
        BigDecimal next = balance.add(effectOf(direction, amount));
        if (next.signum() < 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS",
                "Insufficient balance in " + code);
        }
        balance = next;
        return next;
    }

    public boolean isWallet() { return ownerId != null; }
    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public AccountType getType() { return type; }
    public Long getOwnerId() { return ownerId; }
    public BigDecimal getBalance() { return balance; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
}
