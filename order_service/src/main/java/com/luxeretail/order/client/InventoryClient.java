package com.luxeretail.order.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class InventoryClient {

    private final RestClient restClient;

    public InventoryClient(
            RestClient.Builder builder,
            @Value("${services.inventory.base-url:http://localhost:8082}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public void reserveStock(Long productId, int quantity) {
        restClient.post()
                .uri("/api/inventory/reserve")
                .body(new StockRequest(productId, quantity))
                .retrieve()
                .toBodilessEntity();
    }

    public void releaseStock(Long productId, int quantity) {
        restClient.post()
                .uri("/api/inventory/release")
                .body(new StockRequest(productId, quantity))
                .retrieve()
                .toBodilessEntity();
    }

    public record StockRequest(Long productId, int quantity) {}
}
