package com.finledger.ledger;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {
    boolean existsByEntryTypeAndSourceId(EntryType type, Long sourceId);

    @Query("select e from JournalEntry e where e.sourceReference = :reference order by e.id")
    List<JournalEntry> findBySourceReference(String reference);

    @Query("""
        select e from JournalEntry e
        where e.createdAt >= :from and e.createdAt < :to and (:type is null or e.entryType = :type)
        order by e.id desc""")
    Page<JournalEntry> search(Instant from, Instant to, EntryType type, Pageable page);

    /** Entries whose debits and credits differ. The database trigger makes this impossible; the query proves it. */
    @Query("""
        select l.entry.id from JournalLine l group by l.entry.id
        having sum(case when l.direction = com.finledger.ledger.Direction.DEBIT then l.amount else 0 end)
            <> sum(case when l.direction = com.finledger.ledger.Direction.CREDIT then l.amount else 0 end)""")
    List<Long> findUnbalancedEntryIds();
}
