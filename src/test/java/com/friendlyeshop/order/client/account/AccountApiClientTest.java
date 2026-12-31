package com.friendlyeshop.order.client.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.friendlyeshop.order.model.dto.in.SessionDetails;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class AccountApiClientTest {

    private static final String BASE_URL = "http://account.test";

    private MockRestServiceServer server;

    private AccountApiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AccountApiClient(builder, BASE_URL, JsonMapper.builder().build());
    }

    @Test
    void requestsSessionForwardingCookieHeader() {
        UUID accountId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/accounts/session"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Cookie", "session=abc123"))
                .andRespond(withSuccess("""
                        {"authenticated":true,"id":"%s","email":"buyer@example.com","name":"Buyer"}
                        """.formatted(accountId), MediaType.APPLICATION_JSON));

        SessionDetails session = client.session("session=abc123");

        assertThat(session.authenticated()).isTrue();
        assertThat(session.id()).isEqualTo(accountId);
        assertThat(session.email()).isEqualTo("buyer@example.com");
        assertThat(session.name()).isEqualTo("Buyer");
        assertThat(SessionDetails.class.getRecordComponents()).hasSize(4);
        server.verify();
    }

    @Test
    void resolvesShopNameForSellerAccount() {
        UUID sellerId = UUID.randomUUID();
        server.expect(requestTo(BASE_URL + "/accounts/shops/by-account/" + sellerId))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"x\",\"name\":\"Mi Tienda\"}", MediaType.APPLICATION_JSON));

        assertThat(client.shopName(sellerId)).isEqualTo("Mi Tienda");
        server.verify();
    }
}
