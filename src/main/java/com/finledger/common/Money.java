package com.finledger.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Money rules shared by every module: INR with two decimal places, between ₹0.01 and ₹1,00,00,000. */
public final class Money {
    public static final BigDecimal MAX = new BigDecimal("10000000.00");
    public static final String MIN_TEXT = "0.01";
    public static final String MAX_TEXT = "10000000.00";

    private Money() {}

    /** Normalises scale; rejects amounts with more than two decimal places instead of silently rounding. */
    public static BigDecimal normalize(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.compareTo(MAX) > 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Amount must be between ₹0.01 and ₹1,00,00,000");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Amount can have at most two decimal places");
        }
    }

    public static boolean same(BigDecimal a, BigDecimal b) {
        return a != null && b != null && a.compareTo(b) == 0;
    }
}
