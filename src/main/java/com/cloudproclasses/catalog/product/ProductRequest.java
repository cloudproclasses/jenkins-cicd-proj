package com.cloudproclasses.catalog.product;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** What clients send to create or update a product. Validated before it reaches the service. */
public record ProductRequest(
        @NotBlank
        @Pattern(regexp = "[A-Z0-9-]{3,32}", message = "must be 3-32 characters: A-Z, 0-9 or -")
        String sku,

        @NotBlank @Size(max = 100)
        String name,

        @Size(max = 500)
        String description,

        @NotNull
        @DecimalMin(value = "0.00")
        @DecimalMax(value = "1000000.00")
        @Digits(integer = 7, fraction = 2)
        BigDecimal price,

        @Min(0) @Max(1_000_000)
        int stock) {
}
