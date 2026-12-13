package com.luxeretail.payment.controller;

import com.luxeretail.payment.dto.PaymentRequest;
import com.luxeretail.payment.dto.PaymentResponse;
import com.luxeretail.payment.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    public static final String IDEMPOTENT_REPLAY_HEADER = "Idempotent-Replay";

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * Charges for an order. 201 for a new payment, 200 + {@code Idempotent-Replay: true}
     * when the order was already processed (nothing is charged again).
     * The caller must read {@code status}: SUCCESS or FAILED.
     */
    @PostMapping("/process")
    public ResponseEntity<PaymentResponse> process(@Valid @RequestBody PaymentRequest request) {
        PaymentService.ProcessResult result = paymentService.process(request);
        PaymentResponse body = PaymentResponse.from(result.payment());
        if (result.replay()) {
            return ResponseEntity.ok().header(IDEMPOTENT_REPLAY_HEADER, "true").body(body);
        }
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/payments/{id}").buildAndExpand(body.id()).toUri();
        return ResponseEntity.created(location).body(body);
    }

    @GetMapping("/{id}")
    public PaymentResponse getById(@PathVariable Long id) {
        return PaymentResponse.from(paymentService.getById(id));
    }

    @GetMapping
    public PaymentResponse getByOrderId(@RequestParam String orderId) {
        return PaymentResponse.from(paymentService.getByOrderId(orderId));
    }

    @PostMapping("/{id}/refund")
    public PaymentResponse refund(@PathVariable Long id) {
        return PaymentResponse.from(paymentService.refund(id));
    }
}
