package com.finledger.ledger;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByCode(String code);
    Optional<Account> findByOwnerId(Long ownerId);
    List<Account> findByOwnerIdIn(Collection<Long> ownerIds);
    List<Account> findAllByOrderByIdAsc();

    @Query("select coalesce(sum(a.balance), 0) from Account a where a.ownerId is not null")
    java.math.BigDecimal totalWalletBalance();
}
