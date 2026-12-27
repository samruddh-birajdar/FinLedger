package com.finledger.ledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JournalLineRepository extends JpaRepository<JournalLine, Long> {
    @EntityGraph(attributePaths = {"entry", "account"})
    @Query("""
        select l from JournalLine l
        where l.account.id = :accountId and l.createdAt >= :from and l.createdAt < :to
        order by l.id desc""")
    Page<JournalLine> findForAccount(Long accountId, Instant from, Instant to, Pageable page);

    @EntityGraph(attributePaths = {"entry", "account"})
    @Query("""
        select l from JournalLine l
        where l.createdAt >= :from and l.createdAt < :to and (:accountId is null or l.account.id = :accountId)
        order by l.id""")
    List<JournalLine> findForReport(Long accountId, Instant from, Instant to);

    @EntityGraph(attributePaths = {"account"})
    @Query("select l from JournalLine l where l.entry.id in :entryIds order by l.id")
    List<JournalLine> findByEntryIds(List<Long> entryIds);

    /** Per account: total debits and total credits in a period. Row = [accountId, debits, credits]. */
    @Query("""
        select l.account.id,
               coalesce(sum(case when l.direction = com.finledger.ledger.Direction.DEBIT then l.amount else 0 end), 0),
               coalesce(sum(case when l.direction = com.finledger.ledger.Direction.CREDIT then l.amount else 0 end), 0)
        from JournalLine l where l.createdAt >= :from and l.createdAt < :to group by l.account.id""")
    List<Object[]> totalsByAccount(Instant from, Instant to);

    @Query("select coalesce(sum(l.amount), 0) from JournalLine l where l.direction = :direction")
    BigDecimal total(Direction direction);
}
