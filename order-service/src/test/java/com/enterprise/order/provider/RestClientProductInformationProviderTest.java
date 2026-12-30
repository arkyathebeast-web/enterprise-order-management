package com.enterprise.order.provider;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.UUID;

import com.enterprise.order.config.ProductServiceProperties;
import com.enterprise.order.exception.ProductServiceUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestClientProductInformationProviderTest {

    private MockRestServiceServer server;
    private HttpServer actualServer;

    @AfterEach
    void tearDown() {
        if (actualServer != null) {
            actualServer.stop(0);
        }
    }

    @Test
    void successfulLookupUsesUuidPathAndPreservesBigDecimalPrice() {
        UUID productId = UUID.randomUUID();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andExpect(MockRestRequestMatchers.method(HttpMethod.GET))
                .andRespond(MockRestResponseCreators.withSuccess("""
                        {"id":"%s","sku":"SKU-123","name":"Mechanical Keyboard","description":"Test","category":"Office",
                         "price":1234567890123456.78,"active":true,
                         "createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"}
                        """.formatted(productId), MediaType.APPLICATION_JSON));

        ProductInformation result = provider.resolve(productId).orElseThrow();

        assertEquals(productId, result.productId());
        assertEquals("Mechanical Keyboard", result.productName());
        assertEquals("SKU-123", result.sku());
        assertEquals(new BigDecimal("1234567890123456.78"), result.unitPrice());
        server.verify();
    }

    @Test
    void productService404ReturnsUnavailableLookup() {
        UUID productId = UUID.randomUUID();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withResourceNotFound());

        assertTrue(provider.resolve(productId).isEmpty());
        server.verify();
    }

    @Test
    void productService400ReturnsControlledDownstreamError() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);
        UUID productId = UUID.randomUUID();

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withBadRequest());

        assertThrows(ProductServiceUnavailableException.class, () -> provider.resolve(productId));
        server.verify();
    }

    @Test
    void productService5xxReturnsControlledDownstreamError() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);
        UUID productId = UUID.randomUUID();

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withServerError());

        assertThrows(ProductServiceUnavailableException.class, () -> provider.resolve(productId));
        server.verify();
    }

    @Test
    void malformedOrIncompleteResponseReturnsControlledDownstreamError() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);
        UUID productId = UUID.randomUUID();

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withSuccess(
                        "{\"id\":\"" + productId + "\",\"sku\":\"SKU-1\",\"name\":\"Keyboard\",\"active\":true}",
                        MediaType.APPLICATION_JSON));

        assertThrows(ProductServiceUnavailableException.class, () -> provider.resolve(productId));
        server.verify();
    }

    @Test
    void mismatchedResponseIdIsRejected() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);
        UUID requestedId = UUID.randomUUID();
        UUID returnedId = UUID.randomUUID();

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + requestedId))
                .andRespond(MockRestResponseCreators.withSuccess("""
                        {"id":"%s","sku":"SKU-1","name":"Keyboard","price":10.00,"active":true}
                        """.formatted(returnedId), MediaType.APPLICATION_JSON));

        assertThrows(ProductServiceUnavailableException.class, () -> provider.resolve(requestedId));
        server.verify();
    }

    @Test
    void inactiveProductIsUnavailable() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);
        UUID productId = UUID.randomUUID();

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withSuccess("""
                        {"id":"%s","sku":"SKU-1","name":"Keyboard","price":10.00,"active":false}
                        """.formatted(productId), MediaType.APPLICATION_JSON));

        assertTrue(provider.resolve(productId).isEmpty());
        server.verify();
    }

    @Test
    void connectionFailureReturnsControlledDownstreamError() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }

        RestClientProductInformationProvider provider = new RestClientProductInformationProvider(
                RestClient.builder(), new ProductServiceProperties(
                        "http://localhost:" + port, Duration.ofMillis(500), Duration.ofMillis(500)));

        assertThrows(ProductServiceUnavailableException.class,
                () -> provider.resolve(UUID.randomUUID()));
    }

    @Test
    void readTimeoutReturnsControlledDownstreamError() throws IOException {
        actualServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        actualServer.createContext("/api/products", exchange -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        actualServer.start();

        int port = actualServer.getAddress().getPort();
        RestClientProductInformationProvider provider = new RestClientProductInformationProvider(
                RestClient.builder(), new ProductServiceProperties(
                        "http://localhost:" + port, Duration.ofMillis(500), Duration.ofMillis(30)));

        assertThrows(ProductServiceUnavailableException.class,
                () -> provider.resolve(UUID.randomUUID()));
    }

    @Test
    void zeroDownstreamPriceReturnsControlledDownstreamError() {
        assertRejectedPrice(new BigDecimal("0.00"));
    }

    @Test
    void negativeDownstreamPriceReturnsControlledDownstreamError() {
        assertRejectedPrice(new BigDecimal("-1.00"));
    }

    @Test
    void downstreamPriceWithMoreThan17IntegerDigitsIsRejected() {
        assertRejectedPrice(new BigDecimal("100000000000000000.00"));
    }

    @Test
    void downstreamPriceWithMoreThan2FractionalDigitsIsRejected() {
        assertRejectedPrice(new BigDecimal("10.123"));
    }

    @Test
    void validMaximumSupportedPriceIsAccepted() {
        UUID productId = UUID.randomUUID();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withSuccess("""
                        {"id":"%s","sku":"SKU-MAX","name":"Maximum Price","price":99999999999999999.99,"active":true}
                        """.formatted(productId), MediaType.APPLICATION_JSON));

        ProductInformation result = provider.resolve(productId).orElseThrow();

        assertEquals(new BigDecimal("99999999999999999.99"), result.unitPrice());
        server.verify();
    }

    private RestClientProductInformationProvider provider(RestClient.Builder builder,
            long connectTimeoutMillis, long readTimeoutMillis) {
        RestClient restClient = builder.baseUrl("http://localhost:8082").build();
        return new RestClientProductInformationProvider(restClient);
    }

    private void assertRejectedPrice(BigDecimal price) {
        UUID productId = UUID.randomUUID();
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClientProductInformationProvider provider = provider(builder, 1000, 1000);

        server.expect(MockRestRequestMatchers.requestTo("http://localhost:8082/api/products/" + productId))
                .andRespond(MockRestResponseCreators.withSuccess("""
                        {"id":"%s","sku":"SKU-1","name":"Keyboard","price":%s,"active":true}
                        """.formatted(productId, price), MediaType.APPLICATION_JSON));

        assertThrows(ProductServiceUnavailableException.class, () -> provider.resolve(productId));
        server.verify();
    }
}