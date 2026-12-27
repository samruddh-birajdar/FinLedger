package com.finledger.reconciliation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRun, Long> {
    Optional<ReconciliationRun> findFirstByFileHashOrderByIdDesc(String fileHash);

    @Query("select r from ReconciliationRun r where r.createdAt >= :from and r.createdAt < :to order by r.id desc")
    Page<ReconciliationRun> search(Instant from, Instant to, Pageable page);

    @Query("select r from ReconciliationRun r where r.createdAt >= :from and r.createdAt < :to order by r.id")
    List<ReconciliationRun> findInRange(Instant from, Instant to);

    Optional<ReconciliationRun> findFirstByOrderByIdDesc();
}
