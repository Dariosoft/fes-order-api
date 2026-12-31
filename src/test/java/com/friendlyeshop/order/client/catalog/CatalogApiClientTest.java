package com.friendlyeshop.order.client.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import com.friendlyeshop.order.model.enums.Currency;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CatalogApiClientTest {

    private static final String BASE_URL = "http://catalog.test";

    private MockRestServiceServer server;

    private CatalogApiClient client;

    private UUID productId;

    private UUID tenantId;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CatalogApiClient(builder, BASE_URL);
        productId = UUID.randomUUID();
        tenantId = UUID.randomUUID();
    }

    @Test
    void decodesProductWithConfiguredStock() {
        server.expect(requestTo(url()))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(productJson("7"), MediaType.APPLICATION_JSON));

        Optional<ProductDetails> product = client.product(productId, tenantId);

        assertThat(product).isPresent();
        ProductDetails details = product.orElseThrow();
        assertThat(details.id()).isEqualTo(productId);
        assertThat(details.ownerAccountId()).isEqualTo(tenantId);
        assertThat(details.name()).isEqualTo("Remera");
        assertThat(details.price()).isEqualByComparingTo("1500.50");
        assertThat(details.currency()).isEqualTo(Currency.ARS);
        assertThat(details.stock()).isEqualTo(7);
        assertThat(details.stage()).isEqualTo("ACTIVE");
        server.verify();
    }

    @Test
    void decodesProductWithNullStock() {
        server.expect(requestTo(url()))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(productJson("null"), MediaType.APPLICATION_JSON));

        Optional<ProductDetails> product = client.product(productId, tenantId);

        assertThat(product).isPresent();
        assertThat(product.orElseThrow().stock()).isNull();
    }

    @Test
    void returnsEmptyWhenProductIsNotFound() {
        server.expect(requestTo(url()))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.product(productId, tenantId)).isEmpty();
    }

    @Test
    void rejectsInvalidPayloadFormat() {
        server.expect(requestTo(url()))
                .andRespond(withSuccess("{\"id\":\"not-a-uuid\",\"currency\":\"XXX\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.product(productId, tenantId))
                .isInstanceOf(InvalidOrderException.class);
    }

    private String url() {
        return BASE_URL + "/catalog/products/" + productId + "?ownerAccountId=" + tenantId;
    }

    private String productJson(String stock) {
        return """
                {
                  "id":"%s",
                  "ownerAccountId":"%s",
                  "name":"Remera",
                  "price":1500.50,
                  "currency":"ARS",
                  "stock":%s,
                  "stage":"ACTIVE"
                }
                """.formatted(productId, tenantId, stock);
    }
}
