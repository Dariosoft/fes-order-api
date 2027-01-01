package com.friendlyeshop.order.client.account;

import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.model.dto.in.SessionDetails;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AccountApiClient {

    private final RestClient restClient;

    private final JsonMapper jsonMapper;

    public AccountApiClient(
            RestClient.Builder builder,
            @Value("${app.account-api.base-url}") String baseUrl,
            JsonMapper jsonMapper) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.jsonMapper = jsonMapper;
    }

    public SessionDetails session(String cookieHeader) {
        return restClient.get()
                .uri("/accounts/session")
                .header(HttpHeaders.COOKIE, cookieHeader)
                .retrieve()
                .body(SessionDetails.class);
    }

    public String shopName(UUID sellerAccountId) {
        String payload = restClient.get()
                .uri("/accounts/shops/by-account/{sellerAccountId}", sellerAccountId)
                .retrieve()
                .body(String.class);
        if (payload == null) {
            throw new InvalidOrderException("No se pudo resolver el nombre de la tienda");
        }
        JsonNode name = jsonMapper.readTree(payload).get("name");
        if (name == null || !name.isString()) {
            throw new InvalidOrderException("La tienda no informó su nombre");
        }
        return name.stringValue();
    }
}
