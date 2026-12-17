package com.cloudproclasses.catalog.product;

import java.math.BigDecimal;
import java.time.Instant;

/** A product in the catalog. Immutable: updates create a new instance. */
public record Product(
        long id,
        String sku,
        String name,
        String description,
        BigDecimal price,
        int stock,
        Instant createdAt,
        Instant updatedAt) {

    Product withDetails(ProductRequest request, Instant now) {
        return new Product(id, request.sku(), request.name(), request.description(),
                request.price(), request.stock(), createdAt, now);
    }
}
