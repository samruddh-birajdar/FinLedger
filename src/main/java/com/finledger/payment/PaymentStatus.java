package com.finledger.payment;

/**
 * PROCESSING: wallet debited, funds held in clearing, awaiting bank settlement.
 * SETTLED:    the bank settlement file confirmed the payout (reconciliation).
 * CANCELLED:  reversed before settlement; funds returned to the wallet.
 * FAILED:     rejected (for example insufficient funds); no money moved.
 */
public enum PaymentStatus { PROCESSING, SETTLED, CANCELLED, FAILED }
