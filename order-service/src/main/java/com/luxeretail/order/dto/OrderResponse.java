package com.luxeretail.order.dto;

import com.luxeretail.order.entity.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record OrderResponse(
    Long id,
    Long productId,
    String productSku,
    String productName,
    Integer quantity,
    BigDecimal unitPrice,
    BigDecimal totalAmount,
    String currencyCode,
    OrderStatus status,
    Instant createdAt,
    Instant updatedAt
) {
}