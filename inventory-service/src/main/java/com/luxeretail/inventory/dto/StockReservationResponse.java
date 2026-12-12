package com.luxeretail.inventory.dto;

public record StockReservationResponse(
    Long productId,
    String sku,
    Integer quantityReserved,
    Integer remainingStock
) {}