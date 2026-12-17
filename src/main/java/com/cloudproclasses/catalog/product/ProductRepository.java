package com.cloudproclasses.catalog.product;

import java.util.List;
import java.util.Optional;

/**
 * Storage for products. The app ships with an in-memory implementation; a database-backed
 * one (for example Spring Data JPA) can replace it without changing the service or API.
 */
public interface ProductRepository {

    List<Product> findAll();

    Optional<Product> findById(long id);

    Optional<Product> findBySku(String sku);

    Product save(Product product);

    boolean deleteById(long id);

    long nextId();
}
