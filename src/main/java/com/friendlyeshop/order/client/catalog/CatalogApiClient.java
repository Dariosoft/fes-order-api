package com.friendlyeshop.order.client.catalog;

import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class CatalogApiClient {

    private final RestClient restClient;

    public CatalogApiClient(
            RestClient.Builder builder, @Value("${app.catalog-api.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public Optional<ProductDetails> product(UUID productId, UUID tenantId) {
        try {
            ProductDetails details = restClient.get()
                    .uri("/catalog/products/{productId}?ownerAccountId={tenantId}", productId, tenantId)
                    .retrieve()
                    .body(ProductDetails.class);
            if (details == null) {
                throw new InvalidOrderException("El catálogo devolvió una respuesta vacía");
            }
            return Optional.of(details);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw new InvalidOrderException("No se pudo consultar el catálogo");
        } catch (RestClientException exception) {
            throw new InvalidOrderException("Respuesta inválida del catálogo");
        }
    }
}
