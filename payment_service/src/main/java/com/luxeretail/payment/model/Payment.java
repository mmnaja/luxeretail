package com.luxeretail.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One payment per order. The unique constraint on {@code order_id} is what makes
 * retries idempotent: a second insert for the same order fails instead of charging twice.
 * No card data is stored here (keeps the service out of PCI scope).
 */
@Entity
@Table(name = "payments", uniqueConstraints = @UniqueConstraint(name = "uk_payments_order_id", columnNames = "order_id"))
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The Order Service's order id (a UUID string). */
    @Column(name = "order_id", nullable = false, length = 64)
    private String orderId;

    @Column(name = "customer_id", nullable = false, length = 64)
    private String customerId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PaymentStatus status;

    @Column(name = "gateway_reference", length = 64)
    private String gatewayReference;

    @Column(length = 255)
    private String message;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Optimistic locking: two concurrent refunds of the same payment cannot both win. */
    @Version
    private Long version;

    protected Payment() {
        // for JPA
    }

    public static Payment pending(String orderId, String customerId, BigDecimal amount, String currency) {
        Payment p = new Payment();
        p.orderId = orderId;
        p.customerId = customerId;
        p.amount = amount;
        p.currency = currency;
        p.status = PaymentStatus.PENDING;
        p.message = "Processing";
        return p;
    }

    public void approve(String gatewayReference, String message) {
        this.status = PaymentStatus.SUCCESS;
        this.gatewayReference = gatewayReference;
        this.message = message;
    }

    public void decline(String gatewayReference, String message) {
        this.status = PaymentStatus.FAILED;
        this.gatewayReference = gatewayReference;
        this.message = message;
    }

    public void markRefunded(String message) {
        this.status = PaymentStatus.REFUNDED;
        this.message = message;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getOrderId() { return orderId; }
    public String getCustomerId() { return customerId; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public PaymentStatus getStatus() { return status; }
    public String getGatewayReference() { return gatewayReference; }
    public String getMessage() { return message; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
