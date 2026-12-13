package com.luxeretail.payment.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full stack (controller -> service -> H2) tests of the API contract in README.md.
 * Each test uses its own orderId because they share one in-memory database.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PaymentControllerIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper jsonMapper;

    /** Copy of the record the Order Service deserialises our response into (order_service PaymentClient). */
    record OrderServicePaymentResponse(String id, String orderId, Long customerId, BigDecimal amount,
                                       String currency, String status, String gatewayReference, String message) {
    }

    private ResultActions pay(String orderId, String amount) throws Exception {
        return mvc.perform(post("/api/payments/process")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"orderId": "%s", "customerId": "cust-001", "amount": %s}
                        """.formatted(orderId, amount)));
    }

    /**
     * Exactly what the Order Service's PaymentClient sends: a UUID orderId and a numeric
     * customerId. If this test breaks, checkout breaks.
     */
    @Test
    void acceptsTheOrderServiceRequestFormat() throws Exception {
        String body = """
                {"orderId": "3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f", "customerId": 5,
                 "amount": 250000.00, "currency": "LKR"}
                """;

        String response = mvc.perform(post("/api/payments/process").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        // The Order Service must be able to read our response into its own record.
        OrderServicePaymentResponse parsed = jsonMapper.readValue(response, OrderServicePaymentResponse.class);
        assertThat(parsed.status()).isEqualTo("SUCCESS");
        assertThat(parsed.orderId()).isEqualTo("3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f");
        assertThat(parsed.customerId()).isEqualTo(5L);
        assertThat(parsed.id()).isNotBlank();

        // The Order Service retries with the same body: no second charge, still SUCCESS.
        mvc.perform(post("/api/payments/process").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    void approvesPaymentAndDefaultsCurrencyToLkr() throws Exception {
        pay("order-101", "250000.00")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/payments/")))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.currency").value("LKR"))
                .andExpect(jsonPath("$.gatewayReference", startsWith("SIM-")));
    }

    @Test
    void retryForSameOrderReturnsOriginalPaymentWithoutCharging() throws Exception {
        String first = pay("order-102", "250000.00").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = first.replaceAll(".*\"id\":(\\d+).*", "$1");

        pay("order-102", "250000.00")
                .andExpect(status().isOk())
                .andExpect(header().string(PaymentController.IDEMPOTENT_REPLAY_HEADER, "true"))
                .andExpect(jsonPath("$.id").value(Long.parseLong(id)));
    }

    @Test
    void sameOrderWithDifferentAmountIsConflict() throws Exception {
        pay("order-103", "100.00").andExpect(status().isCreated());

        pay("order-103", "200.00").andExpect(status().isConflict());
    }

    @Test
    void amountAboveLimitIsDeclined() throws Exception {
        pay("order-104", "1250000.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void invalidBodyIsBadRequest() throws Exception {
        mvc.perform(post("/api/payments/process")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": \"\", \"customerId\": \"\", \"amount\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.orderId").exists())
                .andExpect(jsonPath("$.errors.customerId").exists())
                .andExpect(jsonPath("$.errors.amount").exists());
    }

    @Test
    void lookUpByOrderIdAndUnknownIdsAreNotFound() throws Exception {
        pay("order-105", "500.00").andExpect(status().isCreated());

        mvc.perform(get("/api/payments").param("orderId", "order-105"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("order-105"));
        mvc.perform(get("/api/payments").param("orderId", "order-unknown"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/payments/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void successfulPaymentCanBeRefundedOnlyOnce() throws Exception {
        String body = pay("order-106", "750.00").andReturn().getResponse().getContentAsString();
        String id = body.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(post("/api/payments/{id}/refund", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(post("/api/payments/{id}/refund", id))
                .andExpect(status().isConflict());
    }

    @Test
    void failedPaymentCannotBeRefunded() throws Exception {
        String body = pay("order-107", "2000000.00").andReturn().getResponse().getContentAsString();
        String id = body.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(post("/api/payments/{id}/refund", id))
                .andExpect(status().isConflict());
    }

    @Test
    void healthProbesAreUp() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }
}
