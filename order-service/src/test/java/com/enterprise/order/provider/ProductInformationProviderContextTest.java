package com.enterprise.order.provider;

import com.enterprise.order.config.ProductServiceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class ProductInformationProviderContextTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(RestClient.Builder.class, RestClient::builder)
            .withPropertyValues(
                    "product-service.base-url=http://localhost:8082",
                    "product-service.connect-timeout=750",
                    "product-service.read-timeout=1250")
            .withUserConfiguration(ProviderTestConfiguration.class);

    @Test
    void normalRuntimeProfileConstructsExactlyOneRestProvider() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ProductInformationProvider.class);
            assertThat(context).hasSingleBean(RestClientProductInformationProvider.class);

            RestClientProductInformationProvider provider = context
                    .getBean(RestClientProductInformationProvider.class);
            assertThat(provider).isNotNull();

            ProductServiceProperties properties = context.getBean(ProductServiceProperties.class);
            assertThat(properties.baseUrl()).isEqualTo("http://localhost:8082");
            assertThat(properties.connectTimeout()).isEqualTo(java.time.Duration.ofMillis(750));
            assertThat(properties.readTimeout()).isEqualTo(java.time.Duration.ofMillis(1250));
        });
    }

    @Test
    void developmentProfileUsesOnlyDevelopmentProvider() {
        contextRunner.withPropertyValues("spring.profiles.active=development").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ProductInformationProvider.class);
            assertThat(context).hasSingleBean(UnavailableProductInformationProvider.class);
            assertThat(context).doesNotHaveBean(RestClientProductInformationProvider.class);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ProductServiceProperties.class)
    @ComponentScan(basePackageClasses = ProductInformationProvider.class)
    static class ProviderTestConfiguration {
    }
}
