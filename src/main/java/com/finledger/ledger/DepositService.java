package com.finledger.ledger;

import com.finledger.common.ApiException;
import com.finledger.common.Money;
import com.finledger.event.EventRecorder;
import com.finledger.ledger.LedgerDtos.DepositRequest;
import com.finledger.ledger.LedgerDtos.DepositView;
import com.finledger.ledger.LedgerService.Leg;
import com.finledger.security.AppPrincipal;
import com.finledger.user.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administrator deposits into customer wallets: Dr SYS-BANK, Cr WALLET. */
@Service
public class DepositService {
    @PersistenceContext
    private EntityManager em;
    private final LedgerService ledger;
    private final DepositRepository deposits;
    private final UserRepository users;
    private final EventRecorder events;

    public DepositService(LedgerService ledger, DepositRepository deposits, UserRepository users, EventRecorder events) {
        this.ledger = ledger;
        this.deposits = deposits;
        this.users = users;
        this.events = events;
    }

    public record Result(DepositView deposit, boolean replayed) {}

    @Transactional
    public Result deposit(AppPrincipal admin, String idempotencyKey, DepositRequest request) {
        var amount = Money.normalize(request.amount());
        var user = users.findById(request.userId()).orElseThrow(() -> ApiException.notFound("User"));
        if (!user.isEnabled()) throw ApiException.conflict("USER_DISABLED", "Cannot deposit to a disabled user");
        Account wallet = ledger.walletOf(user.getId());
        Account bank = ledger.systemAccount(Account.BANK);
        Map<Long, Account> locked = ledger.lock(List.of(bank.getId(), wallet.getId()));

        var existing = deposits.findByCreatedByAndIdempotencyKey(admin.id(), idempotencyKey);
        if (existing.isPresent()) {
            Deposit d = existing.get();
            if (!d.getAccountId().equals(wallet.getId()) || !Money.same(d.getAmount(), amount)
                || !Objects.equals(d.getNote(), blankToNull(request.note()))) {
                throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "This idempotency key was already used for a different deposit");
            }
            return new Result(view(d, locked.get(wallet.getId())), true);
        }

        String reference = "DEP-" + em.createNativeQuery("select nextval('deposit_reference_seq')").getSingleResult();
        Deposit deposit = deposits.save(new Deposit(reference, wallet.getId(), amount, blankToNull(request.note()),
            idempotencyKey, admin.id()));
        ledger.post(EntryType.DEPOSIT, deposit.getId(), reference, "Deposit to " + wallet.getCode(), admin.id(),
            List.of(Leg.debit(bank, amount), Leg.credit(wallet, amount)));
        events.record("DEPOSIT_RECEIVED", reference, Map.of("reference", reference, "account", wallet.getCode(),
            "amount", amount));
        return new Result(view(deposit, locked.get(wallet.getId())), false);
    }

    private static DepositView view(Deposit d, Account wallet) {
        return new DepositView(d.getId(), d.getReference(), wallet.getCode(), d.getAmount(), d.getNote(),
            d.getCreatedAt(), wallet.getBalance());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
