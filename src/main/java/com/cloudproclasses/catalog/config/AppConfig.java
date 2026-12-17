package com.cloudproclasses.catalog.config;

import com.cloudproclasses.catalog.product.ProductRequest;
import com.cloudproclasses.catalog.product.ProductService;
import java.math.BigDecimal;
import java.time.Clock;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {

    /** Injected instead of calling Instant.now() directly, so tests can use a fixed clock. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** A few sample products so the page isn't empty after a deploy. Turn off with CATALOG_SEED_SAMPLE_DATA=false. */
    @Bean
    @ConditionalOnProperty(name = "catalog.seed-sample-data", havingValue = "true", matchIfMissing = true)
    ApplicationRunner sampleData(ProductService products) {
        return args -> {
            if (!products.findAll().isEmpty()) {
                return;
            }
            products.create(new ProductRequest("KB-100", "Mechanical keyboard",
                    "Tenkeyless, hot-swappable switches", new BigDecimal("89.99"), 25));
            products.create(new ProductRequest("MS-200", "Wireless mouse",
                    "Ergonomic, 70-day battery", new BigDecimal("39.50"), 60));
            products.create(new ProductRequest("MN-270", "27-inch monitor",
                    "1440p, 165 Hz", new BigDecimal("279.00"), 8));
        };
    }
}
