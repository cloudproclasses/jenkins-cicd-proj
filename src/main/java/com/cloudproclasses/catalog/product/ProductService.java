package com.cloudproclasses.catalog.product;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Business rules for products: unique SKUs, not-found handling, timestamps. */
@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ProductRepository repository;
    private final Clock clock;

    public ProductService(ProductRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public List<Product> findAll() {
        return repository.findAll();
    }

    public Product get(long id) {
        return repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
    }

    public synchronized Product create(ProductRequest request) {
        ensureSkuIsFree(request.sku(), null);
        Instant now = clock.instant();
        Product product = new Product(repository.nextId(), request.sku(), request.name(),
                request.description(), request.price(), request.stock(), now, now);
        log.info("product created id={} sku={}", product.id(), product.sku());
        return repository.save(product);
    }

    public synchronized Product update(long id, ProductRequest request) {
        Product existing = get(id);
        ensureSkuIsFree(request.sku(), id);
        log.info("product updated id={}", id);
        return repository.save(existing.withDetails(request, clock.instant()));
    }

    public void delete(long id) {
        if (!repository.deleteById(id)) {
            throw new ProductNotFoundException(id);
        }
        log.info("product deleted id={}", id);
    }

    private void ensureSkuIsFree(String sku, Long ownId) {
        repository.findBySku(sku)
                .filter(other -> ownId == null || other.id() != ownId)
                .ifPresent(other -> {
                    throw new DuplicateSkuException(sku);
                });
    }
}
