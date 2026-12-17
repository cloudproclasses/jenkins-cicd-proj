package com.cloudproclasses.catalog.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests: no Spring, no server, run in milliseconds. */
class ProductServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(new InMemoryProductRepository(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ProductRequest request(String sku) {
        return new ProductRequest(sku, "Desk lamp", "LED", new BigDecimal("24.99"), 5);
    }

    @Test
    void createsProductWithIdAndTimestamps() {
        Product product = service.create(request("LMP-1"));

        assertThat(product.id()).isPositive();
        assertThat(product.sku()).isEqualTo("LMP-1");
        assertThat(product.createdAt()).isEqualTo(NOW);
        assertThat(product.updatedAt()).isEqualTo(NOW);
        assertThat(service.findAll()).containsExactly(product);
    }

    @Test
    void rejectsDuplicateSku() {
        service.create(request("LMP-1"));

        assertThatThrownBy(() -> service.create(request("LMP-1")))
                .isInstanceOf(DuplicateSkuException.class);
    }

    @Test
    void updatesProductAndKeepsCreationTime() {
        Product created = service.create(request("LMP-1"));

        Product updated = service.update(created.id(),
                new ProductRequest("LMP-1", "Desk lamp v2", null, new BigDecimal("29.99"), 3));

        assertThat(updated.name()).isEqualTo("Desk lamp v2");
        assertThat(updated.price()).isEqualByComparingTo("29.99");
        assertThat(updated.createdAt()).isEqualTo(created.createdAt());
    }

    @Test
    void updateCanKeepItsOwnSkuButNotTakeAnother() {
        Product first = service.create(request("LMP-1"));
        service.create(request("LMP-2"));

        assertThat(service.update(first.id(), request("LMP-1")).sku()).isEqualTo("LMP-1");
        assertThatThrownBy(() -> service.update(first.id(), request("LMP-2")))
                .isInstanceOf(DuplicateSkuException.class);
    }

    @Test
    void missingProductIsNotFound() {
        assertThatThrownBy(() -> service.get(999)).isInstanceOf(ProductNotFoundException.class);
        assertThatThrownBy(() -> service.update(999, request("X-999")))
                .isInstanceOf(ProductNotFoundException.class);
        assertThatThrownBy(() -> service.delete(999)).isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    void deletesProduct() {
        Product product = service.create(request("LMP-1"));

        service.delete(product.id());

        assertThat(service.findAll()).isEmpty();
    }
}
