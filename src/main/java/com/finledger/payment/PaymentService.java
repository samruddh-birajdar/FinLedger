package com.finledger.payment;

import com.finledger.common.ApiException;
import com.finledger.common.DateRange;
import com.finledger.common.Money;
import com.finledger.common.PageResponse;
import com.finledger.common.Paging;
import com.finledger.event.EventRecorder;
import com.finledger.ledger.Account;
import com.finledger.ledger.EntryType;
import com.finledger.ledger.LedgerQueryService;
import com.finledger.ledger.LedgerService;
import com.finledger.ledger.LedgerService.Leg;
import com.finledger.payment.PaymentDtos.*;
import com.finledger.reconciliation.ReconciliationRecordRepository;
import com.finledger.security.AppPrincipal;
import com.finledger.user.User;
import com.finledger.user.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Payment lifecycle. All money movement is delegated to {@link LedgerService}. */
@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Set<String> SORTABLE = Set.of("createdAt", "amount", "reference", "status", "payeeName");

    @PersistenceContext
    private EntityManager em;
    private final PaymentRepository payments;
    private final LedgerService ledger;
    private final LedgerQueryService ledgerQueries;
    private final EventRecorder events;
    private final UserRepository users;
    private final ReconciliationRecordRepository reconciliationRecords;

    public PaymentService(PaymentRepository payments, LedgerService ledger, LedgerQueryService ledgerQueries,
                          EventRecorder events, UserRepository users,
                          ReconciliationRecordRepository reconciliationRecords) {
        this.payments = payments;
        this.ledger = ledger;
        this.ledgerQueries = ledgerQueries;
        this.events = events;
        this.users = users;
        this.reconciliationRecords = reconciliationRecords;
    }

    public record Result(Payment payment, boolean replayed) {}

    public record Filter(Long userId, PaymentStatus status, String query, DateRange range,
                         BigDecimal minAmount, BigDecimal maxAmount) {}

    /**
     * Creates and processes a payment in one transaction: Dr wallet, Cr clearing.
     * <p>Idempotency: the wallet row is locked first, then the key is looked up. A concurrent retry with the same
     * key waits for the lock and then finds the committed payment, so it is returned instead of being paid twice.
     * The same key with different details is rejected with 409. A payment that exceeds the balance is stored as
     * FAILED without any ledger posting.</p>
     */
    @Transactional
    public Result create(AppPrincipal me, String idempotencyKey, CreatePaymentRequest request) {
        BigDecimal amount = Money.normalize(request.amount());
        String payee = request.payeeName().trim();
        String payeeAccount = request.payeeAccount().trim().toUpperCase(Locale.ROOT);
        String description = request.description() == null || request.description().isBlank() ? null : request.description().trim();

        Account wallet = ledger.walletOf(me.id());
        Account clearing = ledger.systemAccount(Account.CLEARING);
        Map<Long, Account> locked = ledger.lock(List.of(wallet.getId(), clearing.getId()));

        var existing = payments.findByUserIdAndIdempotencyKey(me.id(), idempotencyKey);
        if (existing.isPresent()) {
            Payment p = existing.get();
            boolean same = p.getPayeeName().equals(payee) && p.getPayeeAccount().equals(payeeAccount)
                && Money.same(p.getAmount(), amount) && Objects.equals(p.getDescription(), description);
            if (!same) {
                throw ApiException.conflict("IDEMPOTENCY_CONFLICT",
                    "This request key was already used for a different payment (" + p.getReference() + ")");
            }
            return new Result(p, true);
        }

        String reference = "PAY-" + em.createNativeQuery("select nextval('payment_reference_seq')").getSingleResult();
        Payment payment = new Payment(reference, me.id(), idempotencyKey, payee, payeeAccount, amount, description);
        if (locked.get(wallet.getId()).getBalance().compareTo(amount) < 0) {
            payment.fail("Insufficient funds");
            payments.save(payment);
            events.record("PAYMENT_FAILED", reference, Map.of("reference", reference, "amount", amount));
            log.info("Payment {} failed: insufficient funds", reference);
            return new Result(payment, false);
        }
        payments.save(payment);
        ledger.post(EntryType.PAYMENT, payment.getId(), reference, "Payment to " + payee, me.id(),
            List.of(Leg.debit(wallet, amount), Leg.credit(clearing, amount)));
        events.record("PAYMENT_CREATED", reference, Map.of("reference", reference, "amount", amount));
        return new Result(payment, false);
    }

    /** Cancels a PROCESSING payment and returns the money: Dr clearing, Cr wallet. Owner or admin only. */
    @Transactional
    public Payment cancel(AppPrincipal me, Long paymentId) {
        Payment found = visible(me, paymentId);
        Account wallet = ledger.walletOf(found.getUserId());
        Account clearing = ledger.systemAccount(Account.CLEARING);
        ledger.lock(List.of(wallet.getId(), clearing.getId()));
        Payment payment = payments.lockById(paymentId).orElseThrow();
        em.refresh(payment);
        payment.cancel();
        ledger.post(EntryType.PAYMENT_REVERSAL, payment.getId(), payment.getReference(),
            "Reversal of payment to " + payment.getPayeeName(), me.id(),
            List.of(Leg.debit(clearing, payment.getAmount()), Leg.credit(wallet, payment.getAmount())));
        events.record("PAYMENT_CANCELLED", payment.getReference(), Map.of("reference", payment.getReference()));
        log.info("Payment {} cancelled by user {}", payment.getReference(), me.id());
        return payment;
    }

    /**
     * Settles a PROCESSING payment confirmed by the bank: Dr clearing, Cr bank. The caller (reconciliation) must
     * already hold the clearing and bank locks and the payment row lock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void settle(Payment payment, BigDecimal settledAmount, Instant settledAt, Long actorId) {
        payment.settle(settledAmount, settledAt);
        Account clearing = ledger.systemAccount(Account.CLEARING);
        Account bank = ledger.systemAccount(Account.BANK);
        ledger.post(EntryType.SETTLEMENT, payment.getId(), payment.getReference(),
            "Settlement of payment to " + payment.getPayeeName(), actorId,
            List.of(Leg.debit(clearing, settledAmount), Leg.credit(bank, settledAmount)));
        events.record("PAYMENT_SETTLED", payment.getReference(), Map.of("reference", payment.getReference(),
            "amount", settledAmount));
    }

    @Transactional(readOnly = true)
    public PaymentDetail detail(AppPrincipal me, Long id) {
        Payment p = visible(me, id);
        String owner = me.isAdmin() ? users.findById(p.getUserId()).map(User::getEmail).orElse(null) : null;
        var notes = reconciliationRecords.findByPaymentIdOrderByIdDesc(p.getId()).stream()
            .map(r -> new ReconciliationNote(r.getRun().getId(), r.getOutcome().name(), r.getReportedAmount(),
                r.getMessage(), r.getReviewStatus().name(), r.getCreatedAt()))
            .toList();
        return new PaymentDetail(PaymentView.of(p), owner, ledgerQueries.entriesFor(p.getReference()), notes);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentView> search(Filter filter, int page, int size, String sort, String direction) {
        String sortField = SORTABLE.contains(sort) ? sort : "createdAt";
        Sort order = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC, sortField)
            .and(Sort.by(Sort.Direction.DESC, "id"));
        return PageResponse.of(payments.findAll(specification(filter), Paging.of(page, size, order)), PaymentView::of);
    }

    @Transactional(readOnly = true)
    public List<Payment> list(Filter filter) {
        return payments.findAll(specification(filter), Sort.by("createdAt", "id"));
    }

    public static Specification<Payment> specification(Filter f) {
        return (root, cq, cb) -> {
            var where = new ArrayList<Predicate>();
            if (f.userId() != null) where.add(cb.equal(root.get("userId"), f.userId()));
            if (f.status() != null) where.add(cb.equal(root.get("status"), f.status()));
            if (f.query() != null && !f.query().isBlank()) {
                String like = "%" + f.query().trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                where.add(cb.or(cb.like(cb.lower(root.get("reference")), like, '\\'),
                    cb.like(cb.lower(root.get("payeeName")), like, '\\'),
                    cb.like(cb.lower(root.get("payeeAccount")), like, '\\')));
            }
            if (f.range() != null && f.range().from() != null) where.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.range().from()));
            if (f.range() != null && f.range().to() != null) where.add(cb.lessThan(root.get("createdAt"), f.range().to()));
            if (f.minAmount() != null) where.add(cb.greaterThanOrEqualTo(root.get("amount"), f.minAmount()));
            if (f.maxAmount() != null) where.add(cb.lessThanOrEqualTo(root.get("amount"), f.maxAmount()));
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /** Users can only see their own payments; another user's payment looks like it does not exist. */
    private Payment visible(AppPrincipal me, Long id) {
        Payment p = payments.findById(id).orElseThrow(() -> ApiException.notFound("Payment"));
        if (!me.isAdmin() && !p.getUserId().equals(me.id())) throw ApiException.notFound("Payment");
        return p;
    }
}
