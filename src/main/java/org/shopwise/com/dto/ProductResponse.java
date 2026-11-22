package org.shopwise.com.dto;

import java.math.BigDecimal;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String category,
        String description,
        BigDecimal price,
        BigDecimal rating,
        String badge,
        String imageUrl,
        boolean active
) {}