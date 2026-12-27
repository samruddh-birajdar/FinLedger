package com.finledger.ledger;

import com.finledger.common.ApiException;
import com.finledger.user.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only class that changes account balances. Every change is a balanced journal entry:
 * <ol>
 *   <li>the legs must have equal debit and credit totals;</li>
 *   <li>the accounts are locked with SELECT ... FOR UPDATE in ascending id order, so concurrent postings queue up
 *       instead of deadlocking or overwriting each other;</li>
 *   <li>a balance may never become negative (no overdraft);</li>
 *   <li>a (type, source) pair can only be posted once, so retries cannot post twice.</li>
 * </ol>
 * PostgreSQL re-checks rules 1, 3 and 4 with a deferred trigger, check constraints and a unique key.
 */
@Service
public class LedgerService {
    @PersistenceContext
    private EntityManager em;
    private final AccountRepository accounts;
    private final JournalEntryRepository entries;

    public LedgerService(AccountRepository accounts, JournalEntryRepository entries) {
        this.accounts = accounts;
        this.entries = entries;
    }

    /** One side of a posting. */
    public record Leg(Long accountId, Direction direction, BigDecimal amount) {
        public static Leg debit(Account account, BigDecimal amount) { return new Leg(account.getId(), Direction.DEBIT, amount); }
        public static Leg credit(Account account, BigDecimal amount) { return new Leg(account.getId(), Direction.CREDIT, amount); }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Account openWallet(User owner) {
        return accounts.save(new Account("WALLET-" + owner.getId(), "Wallet of " + owner.getFullName(),
            AccountType.LIABILITY, owner.getId()));
    }

    @Transactional(readOnly = true)
    public Account systemAccount(String code) {
        return accounts.findByCode(code).orElseThrow(() -> new IllegalStateException("Missing system account " + code));
    }

    @Transactional(readOnly = true)
    public Account walletOf(Long userId) {
        return accounts.findByOwnerId(userId)
            .orElseThrow(() -> ApiException.conflict("NO_WALLET", "This user has no wallet account"));
    }

    /**
     * Locks the given accounts in ascending id order and returns them by id. Callers that must check something
     * before posting (idempotency, balance) call this first; {@link #post} then re-uses the locks.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, Account> lock(Collection<Long> accountIds) {
        Map<Long, Account> locked = new LinkedHashMap<>();
        accountIds.stream().distinct().sorted().forEach(id -> {
            Account account = em.find(Account.class, id);
            if (account == null) throw ApiException.notFound("Account " + id);
            // Re-read the row with SELECT ... FOR UPDATE so the balance we change is the latest committed one.
            em.refresh(account, LockModeType.PESSIMISTIC_WRITE);
            locked.put(id, account);
        });
        return locked;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public JournalEntry post(EntryType type, Long sourceId, String sourceReference, String description,
                             Long actorId, List<Leg> legs) {
        validateBalanced(legs);
        Map<Long, Account> locked = lock(legs.stream().map(Leg::accountId).toList());
        if (entries.existsByEntryTypeAndSourceId(type, sourceId)) {
            throw ApiException.conflict("DUPLICATE_POSTING", type + " for " + sourceReference + " has already been posted");
        }
        JournalEntry entry = new JournalEntry(type, sourceId, sourceReference, description, actorId);
        for (Leg leg : legs) {
            Account account = locked.get(leg.accountId());
            BigDecimal after = account.apply(leg.direction(), leg.amount());
            entry.addLine(new JournalLine(entry, account, leg.direction(), leg.amount(), after));
        }
        em.persist(entry);
        return entry;
    }

    static void validateBalanced(List<Leg> legs) {
        if (legs.size() < 2) throw new IllegalArgumentException("A journal entry needs at least two lines");
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (Leg leg : legs) {
            if (leg.amount() == null || leg.amount().signum() <= 0) {
                throw new IllegalArgumentException("Journal line amounts must be positive");
            }
            if (leg.direction() == Direction.DEBIT) debits = debits.add(leg.amount());
            else credits = credits.add(leg.amount());
        }
        if (debits.compareTo(credits) != 0) {
            throw new IllegalArgumentException("Unbalanced journal entry: debits " + debits + " credits " + credits);
        }
    }
}
