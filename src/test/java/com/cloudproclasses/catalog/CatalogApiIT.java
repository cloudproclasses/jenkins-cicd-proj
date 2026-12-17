package com.cloudproclasses.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Integration tests: start the whole application on a random port and call it over real HTTP,
 * exactly like a client would. Run by the Maven Failsafe plugin in the `verify` phase.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"APP_VERSION=sha-test123", "APP_COMMIT=abc123"})
class CatalogApiIT {

    private final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int port;

    private HttpResponse<String> send(String method, String path, String json)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        builder.method(method, json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json));
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send("GET", path, null);
    }

    private static String product(String sku, String price) {
        return """
                {"sku":"%s","name":"Test product","description":"from a test","price":%s,"stock":3}
                """.formatted(sku, price);
    }

    @Test
    void servesTheWebPage() throws Exception {
        HttpResponse<String> res = get("/");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("<h1>");
    }

    @Test
    void listsSampleProducts() throws Exception {
        HttpResponse<String> res = get("/api/v1/products");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"sku\":\"KB-100\"");
    }

    @Test
    void createReadUpdateDelete() throws Exception {
        HttpResponse<String> created = send("POST", "/api/v1/products", product("IT-CRUD-1", "12.50"));
        assertThat(created.statusCode()).isEqualTo(201);
        String location = created.headers().firstValue("Location").orElseThrow();
        assertThat(location).matches("/api/v1/products/\\d+");

        assertThat(get(location).body()).contains("\"sku\":\"IT-CRUD-1\"");

        HttpResponse<String> updated = send("PUT", location, product("IT-CRUD-1", "15.00"));
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(updated.body()).contains("\"price\":15");

        assertThat(send("DELETE", location, null).statusCode()).isEqualTo(204);
        assertThat(get(location).statusCode()).isEqualTo(404);
    }

    @Test
    void invalidInputReturnsProblemWithFieldErrors() throws Exception {
        HttpResponse<String> res = send("POST", "/api/v1/products", product("bad sku", "-1"));

        assertThat(res.statusCode()).isEqualTo(400);
        assertThat(res.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(res.body()).contains("\"sku\"").contains("\"price\"");
    }

    @Test
    void duplicateSkuIsConflict() throws Exception {
        assertThat(send("POST", "/api/v1/products", product("IT-DUP-1", "1.00")).statusCode()).isEqualTo(201);

        HttpResponse<String> res = send("POST", "/api/v1/products", product("IT-DUP-1", "1.00"));

        assertThat(res.statusCode()).isEqualTo(409);
        assertThat(res.body()).contains("already exists");
    }

    @Test
    void unknownProductIsNotFound() throws Exception {
        HttpResponse<String> res = get("/api/v1/products/999999");

        assertThat(res.statusCode()).isEqualTo(404);
        assertThat(res.body()).contains("Product 999999 not found");
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        assertThat(send("POST", "/api/v1/products", "{not json").statusCode()).isEqualTo(400);
    }

    @Test
    void healthProbesAreUp() throws Exception {
        assertThat(get("/actuator/health/liveness").body()).contains("UP");
        assertThat(get("/actuator/health/readiness").body()).contains("UP");
    }

    @Test
    void infoShowsTheRelease() throws Exception {
        HttpResponse<String> res = get("/actuator/info");

        assertThat(res.body()).contains("sha-test123").contains("abc123");
    }

    @Test
    void setsSecurityHeaders() throws Exception {
        HttpResponse<String> res = get("/actuator/health");

        assertThat(res.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        assertThat(res.headers().firstValue("Content-Security-Policy")).isPresent();
    }
}
