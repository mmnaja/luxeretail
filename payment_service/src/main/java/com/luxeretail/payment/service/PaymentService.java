package com.luxeretail.payment.service;

import com.luxeretail.payment.dto.PaymentRequest;
import com.luxeretail.payment.exception.PaymentConflictException;
import com.luxeretail.payment.exception.PaymentNotFoundException;
import com.luxeretail.payment.gateway.GatewayResult;
import com.luxeretail.payment.gateway.PaymentGateway;
import com.luxeretail.payment.model.Payment;
import com.luxeretail.payment.model.PaymentStatus;
import com.luxeretail.payment.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Payment use cases.
 * <p>
 * The methods here are deliberately <b>not</b> {@code @Transactional}: each repository call
 * runs in its own short transaction and the (possibly slow) gateway call happens between
 * them. During a flash sale this keeps database connections free instead of holding one
 * open for the whole gateway round trip.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository repository;
    private final PaymentGateway gateway;
    private final PaymentMetrics metrics;

    public PaymentService(PaymentRepository repository, PaymentGateway gateway, PaymentMetrics metrics) {
        this.repository = repository;
        this.gateway = gateway;
        this.metrics = metrics;
    }

    /** Result of {@link #process}: the payment, and whether it already existed (idempotent replay). */
    public record ProcessResult(Payment payment, boolean replay) {
    }

    public ProcessResult process(PaymentRequest request) {
        String currency = request.currencyOrDefault();

        var existing = repository.findByOrderId(request.orderId());
        if (existing.isPresent()) {
            return replay(existing.get(), request, currency);
        }

        // 1. Claim the order. The unique order_id constraint guarantees that only one
        //    request per order ever reaches the gateway, even under concurrent retries.
        Payment payment;
        try {
            payment = repository.saveAndFlush(
                    Payment.pending(request.orderId(), request.customerId(), request.amount(), currency));
        } catch (DataIntegrityViolationException race) {
            Payment winner = repository.findByOrderId(request.orderId()).orElseThrow(() -> race);
            return replay(winner, request, currency);
        }

        // 2. Call the gateway outside any DB transaction.
        GatewayResult result;
        try {
            result = metrics.timeGateway(() -> gateway.charge(request.orderId(), request.amount(), currency));
        } catch (RuntimeException e) {
            log.warn("Gateway error for orderId={}: {}", request.orderId(), e.getClass().getSimpleName());
            result = new GatewayResult(false, null, "Declined: payment gateway unavailable");
        }

        // 3. Store the outcome.
        if (result.approved()) {
            payment.approve(result.reference(), result.message());
        } else {
            payment.decline(result.reference(), result.message());
        }
        payment = repository.save(payment);
        metrics.recordOutcome(payment.getStatus());
        log.info("Payment id={} orderId={} status={}", payment.getId(), payment.getOrderId(), payment.getStatus());
        return new ProcessResult(payment, false);
    }

    public Payment getById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new PaymentNotFoundException("No payment with id " + id));
    }

    public Payment getByOrderId(String orderId) {
        return repository.findByOrderId(orderId)
                .orElseThrow(() -> new PaymentNotFoundException("No payment for orderId " + orderId));
    }

    /**
     * Refunds a SUCCESS payment. If two refund requests race, the {@code @Version} check makes
     * the second save fail (mapped to 409), so a payment is never refunded twice.
     */
    public Payment refund(Long id) {
        Payment payment = getById(id);
        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new PaymentConflictException(
                    "Only SUCCESS payments can be refunded; payment " + id + " is " + payment.getStatus());
        }

        GatewayResult result = metrics.timeGateway(
                () -> gateway.refund(payment.getGatewayReference(), payment.getAmount(), payment.getCurrency()));
        if (!result.approved()) {
            throw new PaymentConflictException("Refund was rejected by the gateway: " + result.message());
        }

        payment.markRefunded(result.message());
        Payment saved = repository.save(payment);
        metrics.recordOutcome(saved.getStatus());
        log.info("Payment id={} orderId={} refunded", saved.getId(), saved.getOrderId());
        return saved;
    }

    private ProcessResult replay(Payment existing, PaymentRequest request, String currency) {
        boolean sameCharge = existing.getAmount().compareTo(request.amount()) == 0
                && existing.getCurrency().equals(currency);
        if (!sameCharge) {
            throw new PaymentConflictException("orderId " + request.orderId()
                    + " was already submitted with a different amount or currency");
        }
        return new ProcessResult(existing, true);
    }
}
