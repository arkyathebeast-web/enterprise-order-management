package com.enterprise.gateway.fallback;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class FallbackControllerTest {

    private final FallbackController fallbackController = new FallbackController();

    @Test
    void returnsServiceUnavailableWithHelpfulMessage() {
        ResponseEntity<?> response = fallbackController.fallback();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isEqualTo(java.util.Map.of(
                "message", "The requested service is temporarily unavailable. Please try again later."));
    }
}
