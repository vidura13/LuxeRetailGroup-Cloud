package com.luxeretail.order.dto;

import java.math.BigDecimal;

public record InventoryProductResponse(
    Long id,
    String sku,
    String name,
    BigDecimal price,
    String currencyCode,
    Boolean active
) {
}