package com.finledger.payment;

import com.finledger.common.ApiException;

/** Validates the Idempotency-Key header that clients send with every money-moving POST. */
public final class IdempotencyKey {
    private IdempotencyKey() {}

    public static String require(String key) {
        if (key == null || !key.matches("[A-Za-z0-9-]{8,64}")) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY",
                "Idempotency-Key must be 8 to 64 letters, digits or hyphens");
        }
        return key;
    }
}
