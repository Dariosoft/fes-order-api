package com.friendlyeshop.order.model.dto.in;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SessionDetails(boolean authenticated, UUID id, String email, String name) {
}
