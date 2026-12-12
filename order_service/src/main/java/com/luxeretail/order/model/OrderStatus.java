package com.luxeretail.order.model;

public enum OrderStatus {
    PENDING,
    INVENTORY_RESERVED,
    PAYMENT_PROCESSING,
    CONFIRMED,
    PAYMENT_FAILED,
    REJECTED,
    CANCELLED
}
