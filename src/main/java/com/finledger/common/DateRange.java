package com.finledger.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * An inclusive date range chosen by the user (dates are interpreted in Indian Standard Time), converted to a
 * half-open instant range [from, to) for queries. Either end may be open.
 */
public record DateRange(Instant from, Instant to) {
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int MAX_DAYS = 3660;

    public static DateRange of(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "The end date must be on or after the start date");
        }
        if (from != null && to != null && from.plusDays(MAX_DAYS).isBefore(to)) {
            throw ApiException.badRequest("INVALID_DATE_RANGE", "The date range is too long");
        }
        return new DateRange(from == null ? null : from.atStartOfDay(ZONE).toInstant(),
            to == null ? null : to.plusDays(1).atStartOfDay(ZONE).toInstant());
    }

    /** Lower bound for queries that need a concrete value. */
    public Instant fromOrMin() { return from == null ? Instant.parse("2000-01-01T00:00:00Z") : from; }

    /** Upper bound (exclusive) for queries that need a concrete value. */
    public Instant toOrMax() { return to == null ? Instant.parse("9999-01-01T00:00:00Z") : to; }
}
