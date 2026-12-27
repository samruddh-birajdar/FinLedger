package com.finledger.reconciliation;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReconciliationRecordRepository extends JpaRepository<ReconciliationRecord, Long> {
    @EntityGraph(attributePaths = "run")
    List<ReconciliationRecord> findByPaymentIdOrderByIdDesc(Long paymentId);

    @EntityGraph(attributePaths = "run")
    @Query("""
        select r from ReconciliationRecord r
        where (:runId is null or r.run.id = :runId)
          and (:outcome is null or r.outcome = :outcome)
          and (:review is null or r.reviewStatus = :review)
        order by r.id""")
    Page<ReconciliationRecord> search(Long runId, Outcome outcome, ReviewStatus review, Pageable page);

    @EntityGraph(attributePaths = "run")
    @Query("select r from ReconciliationRecord r where r.createdAt >= :from and r.createdAt < :to order by r.run.id, r.id")
    List<ReconciliationRecord> findInRange(Instant from, Instant to);

    long countByReviewStatus(ReviewStatus status);
}
