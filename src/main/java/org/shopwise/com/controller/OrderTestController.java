package org.shopwise.com.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class OrderTestController {

    @GetMapping("/api/orders/test/slow")
    public Map<String, String> slowOrderResponse() {

        try {
            // Deliberately simulate a slow service response
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Slow order request was interrupted", e);
        }

        return Map.of(
                "service", "order-service",
                "status", "SUCCESS",
                "message", "Slow order response completed after 5 seconds"
        );
    }
}
