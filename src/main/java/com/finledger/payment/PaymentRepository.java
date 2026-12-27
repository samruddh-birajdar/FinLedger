package com.finledger.payment;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {
    Optional<Payment> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.reference = :reference")
    Optional<Payment> lockByReference(String reference);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> lockById(Long id);

    /** PROCESSING payments created before a cut-off: candidates that a settlement file should contain. */
    @Query("select p from Payment p where p.status = com.finledger.payment.PaymentStatus.PROCESSING and p.createdAt < :before order by p.id")
    List<Payment> findProcessingCreatedBefore(Instant before);

    /** Row = [status, count, sum(amount)] for payments created in a period, optionally for one user. */
    @Query("""
        select p.status, count(p), coalesce(sum(p.amount), 0) from Payment p
        where p.createdAt >= :from and p.createdAt < :to and (:userId is null or p.userId = :userId)
        group by p.status""")
    List<Object[]> summarizeByStatus(Long userId, Instant from, Instant to);

    @Query("""
        select coalesce(sum(p.amount), 0) from Payment p
        where p.status in (com.finledger.payment.PaymentStatus.PROCESSING, com.finledger.payment.PaymentStatus.SETTLED)
          and p.createdAt >= :from and (:userId is null or p.userId = :userId)""")
    BigDecimal totalPaidSince(Long userId, Instant from);
}
