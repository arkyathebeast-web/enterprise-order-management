package com.enterprise.order.provider;

import java.net.http.HttpClient;
import java.util.Optional;
import java.util.UUID;

import com.enterprise.order.config.ProductServiceProperties;
import com.enterprise.order.exception.ProductServiceUnavailableException;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@Profile("!development")
public class RestClientProductInformationProvider implements ProductInformationProvider {

    private final RestClient restClient;

    RestClientProductInformationProvider(RestClient restClient) {
        this.restClient = restClient;
    }

    @Autowired
    public RestClientProductInformationProvider(RestClient.Builder builder,
            ProductServiceProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        this.restClient = builder
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public Optional<ProductInformation> resolve(UUID productId) {
        if (productId == null) {
            throw new IllegalArgumentException("Product ID is required");
        }

        try {
            ProductResponse response = restClient.get()
                    .uri("/api/products/{id}", productId)
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (request, httpResponse) -> {
                        throw new ProductNotFoundResponseException();
                    })
                    .onStatus(status -> status.value() == 400, (request, httpResponse) -> {
                        throw new ProductServiceUnavailableException(
                                "Product Service returned an unexpected contract or request error");
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (request, httpResponse) -> {
                        throw new ProductServiceUnavailableException(
                                "Product Service is currently unavailable");
                    })
                    .onStatus(status -> status.is4xxClientError() || status.is3xxRedirection(),
                            (request, httpResponse) -> {
                                throw new ProductServiceUnavailableException(
                                        "Product Service returned an unexpected downstream response");
                            })
                    .body(ProductResponse.class);

            if (response == null) {
                throw downstreamError();
            }
            if (response.id() == null || response.sku() == null || response.name() == null
                    || response.price() == null || response.active() == null) {
                throw downstreamError();
            }
            if (!response.id().equals(productId)) {
                throw downstreamError();
            }
            if (!response.active()) {
                return Optional.empty();
            }
            if (response.sku().isBlank() || response.name().isBlank()) {
                throw downstreamError();
            }
            validatePriceContract(response.price());

            return Optional.of(new ProductInformation(
                    response.id(), response.name(), response.sku(), response.price()));
        } catch (ProductNotFoundResponseException exception) {
            return Optional.empty();
        } catch (ProductServiceUnavailableException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw downstreamError();
        }
    }

    private ProductServiceUnavailableException downstreamError() {
        return new ProductServiceUnavailableException("Product information service returned invalid data");
    }

    private void validatePriceContract(java.math.BigDecimal price) {
        if (price.signum() <= 0) {
            throw new ProductServiceUnavailableException("Product price is not strictly positive");
        }
        if (price.scale() > 2) {
            throw new ProductServiceUnavailableException("Product price exceeds the supported two fractional digits");
        }

        java.math.BigDecimal normalized = price.stripTrailingZeros();
        int integerDigits = normalized.precision() - normalized.scale();
        if (integerDigits > 17) {
            throw new ProductServiceUnavailableException("Product price exceeds the supported NUMERIC(19,2) range");
        }
    }

    private record ProductResponse(
            UUID id,
            String sku,
            String name,
            String description,
            String category,
            java.math.BigDecimal price,
            Boolean active,
            java.time.Instant createdAt,
            java.time.Instant updatedAt) {
    }

    private static final class ProductNotFoundResponseException extends RuntimeException {
    }
}