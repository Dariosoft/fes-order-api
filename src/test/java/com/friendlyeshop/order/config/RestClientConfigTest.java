package com.friendlyeshop.order.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RestClientConfigTest {

    @Test
    void providesRestClientBuilder() {
        assertThat(new RestClientConfig().restClientBuilder()).isNotNull();
    }
}
