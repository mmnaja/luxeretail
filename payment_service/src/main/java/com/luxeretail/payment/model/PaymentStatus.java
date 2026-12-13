package com.luxeretail.payment.model;

public enum PaymentStatus {
    /** Row created, gateway call in progress. */
    PENDING,
    /** Gateway approved the charge. */
    SUCCESS,
    /** Gateway declined the charge (or could not be reached). */
    FAILED,
    /** A SUCCESS payment that has since been refunded. */
    REFUNDED
}
