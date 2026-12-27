package com.finledger.report;

import com.finledger.payment.Payment;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Aggregations that are clearer in SQL (grouping by calendar day in Indian Standard Time). */
public interface ReportRepository extends Repository<Payment, Long> {
    /** Row = [date, count, amount]. */
    @Query(nativeQuery = true, value = """
        select cast(p.created_at at time zone 'Asia/Kolkata' as date) as day, count(*), coalesce(sum(p.amount), 0)
        from payments p
        where p.created_at >= :from and p.created_at < :to
          and (cast(:userId as bigint) is null or p.user_id = cast(:userId as bigint))
        group by day order by day""")
    List<Object[]> dailyPayments(Long userId, Instant from, Instant to);

    /** Row = [outcome, count]. */
    @Query("""
        select r.outcome, count(r) from ReconciliationRecord r
        where r.createdAt >= :from and r.createdAt < :to group by r.outcome order by r.outcome""")
    List<Object[]> outcomes(Instant from, Instant to);
}
