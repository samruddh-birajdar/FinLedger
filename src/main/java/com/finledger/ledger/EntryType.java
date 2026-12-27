package com.finledger.ledger;

/**
 * The business events that move money, and their postings:
 * <pre>
 *   DEPOSIT           Dr SYS-BANK       Cr WALLET        (customer funds received)
 *   PAYMENT           Dr WALLET         Cr SYS-CLEARING  (payment accepted, funds in transit)
 *   PAYMENT_REVERSAL  Dr SYS-CLEARING   Cr WALLET        (payment cancelled before settlement)
 *   SETTLEMENT        Dr SYS-CLEARING   Cr SYS-BANK      (bank confirmed the payout)
 * </pre>
 */
public enum EntryType { DEPOSIT, PAYMENT, PAYMENT_REVERSAL, SETTLEMENT }
