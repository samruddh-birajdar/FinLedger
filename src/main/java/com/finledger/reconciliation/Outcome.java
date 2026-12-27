package com.finledger.reconciliation;

/** Result of comparing one settlement row (or one expected payment) with the internal records. */
public enum Outcome {
    /** Payment was PROCESSING and amounts agree: settled now, ledger posted. */
    MATCHED,
    /** Payment was already settled for this amount (file re-sent): nothing posted again. */
    ALREADY_SETTLED,
    /** Payment exists but the bank reported a different amount. */
    AMOUNT_MISMATCH,
    /** The bank reported a reference FinLedger does not know. */
    NOT_FOUND,
    /** The same reference appears more than once in the file; only the first is used. */
    DUPLICATE_IN_FILE,
    /** The row could not be parsed (bad reference, amount or date). */
    INVALID_ROW,
    /** The payment is cancelled/failed, or settled for a different amount, yet appears in the file. */
    INVALID_STATE,
    /** A PROCESSING payment that the settlement file did not contain. */
    MISSING_IN_FILE;

    public boolean needsReview() {
        return this != MATCHED && this != ALREADY_SETTLED;
    }
}
