package org.shopwise.com.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record CreateOrderRequest(
        @NotBlank(message = "Customer ID is required")  String customerId,
        @NotEmpty(message = "Order must contain at least one item")
        List<@Valid OrderItemRequest> items) {

    public record OrderItemRequest(
            @NotBlank(message = "Product ID is required") String productId,
            @NotNull(message = "Quantity is required")
            @Positive(message = "Quantity must be greater than zero") Integer quantity

    ) {}
}
