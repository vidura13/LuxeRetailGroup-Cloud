package com.luxeretail.inventory.dto;

public record StockResponse(
    Long productId,
    String sku,
    Integer availableQuantity
) {}