package com.luxeretail.payment.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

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

    private ResultActions pay(long orderId, String amount) throws Exception {
        return mvc.perform(post("/api/payments/process")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"orderId": %d, "customerId": "cust-001", "amount": %s}
                        """.formatted(orderId, amount)));
    }

    @Test
    void approvesPaymentAndDefaultsCurrencyToLkr() throws Exception {
        pay(101, "250000.00")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/payments/")))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.currency").value("LKR"))
                .andExpect(jsonPath("$.gatewayReference", startsWith("SIM-")));
    }

    @Test
    void retryForSameOrderReturnsOriginalPaymentWithoutCharging() throws Exception {
        String first = pay(102, "250000.00").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = first.replaceAll(".*\"id\":(\\d+).*", "$1");

        pay(102, "250000.00")
                .andExpect(status().isOk())
                .andExpect(header().string(PaymentController.IDEMPOTENT_REPLAY_HEADER, "true"))
                .andExpect(jsonPath("$.id").value(Long.parseLong(id)));
    }

    @Test
    void sameOrderWithDifferentAmountIsConflict() throws Exception {
        pay(103, "100.00").andExpect(status().isCreated());

        pay(103, "200.00").andExpect(status().isConflict());
    }

    @Test
    void amountAboveLimitIsDeclined() throws Exception {
        pay(104, "1250000.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void invalidBodyIsBadRequest() throws Exception {
        mvc.perform(post("/api/payments/process")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\": -1, \"customerId\": \"\", \"amount\": 0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void lookUpByOrderIdAndUnknownIdsAreNotFound() throws Exception {
        pay(105, "500.00").andExpect(status().isCreated());

        mvc.perform(get("/api/payments").param("orderId", "105"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(105));
        mvc.perform(get("/api/payments").param("orderId", "999999"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/payments/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void successfulPaymentCanBeRefundedOnlyOnce() throws Exception {
        String body = pay(106, "750.00").andReturn().getResponse().getContentAsString();
        String id = body.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(post("/api/payments/{id}/refund", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(post("/api/payments/{id}/refund", id))
                .andExpect(status().isConflict());
    }

    @Test
    void failedPaymentCannotBeRefunded() throws Exception {
        String body = pay(107, "2000000.00").andReturn().getResponse().getContentAsString();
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
