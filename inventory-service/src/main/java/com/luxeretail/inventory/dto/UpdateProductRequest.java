package com.luxeretail.inventory.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record UpdateProductRequest(

    @NotBlank
    @Size(max = 50)
    String sku,

    @NotBlank
    @Size(max = 150)
    String name,

    @Size(max = 1000)
    String description,

    @NotNull
    @DecimalMin("0.01")
    @Digits(integer = 10, fraction = 2)
    BigDecimal price,

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$",
             message = "Currency code must contain three uppercase letters")
    String currencyCode,

    @NotNull
    @Min(0)
    Integer stockQuantity

) {}