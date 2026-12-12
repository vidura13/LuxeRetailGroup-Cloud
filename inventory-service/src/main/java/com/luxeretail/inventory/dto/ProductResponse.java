package com.luxeretail.inventory.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(

    Long id,
    String sku,
    String name,
    String description,
    BigDecimal price,
    String currencyCode,
    Integer stockQuantity,
    boolean active,
    Instant createdAt,
    Instant updatedAt

) {}