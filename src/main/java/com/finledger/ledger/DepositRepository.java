package com.finledger.ledger;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepositRepository extends JpaRepository<Deposit, Long> {
    Optional<Deposit> findByCreatedByAndIdempotencyKey(Long createdBy, String idempotencyKey);
}
