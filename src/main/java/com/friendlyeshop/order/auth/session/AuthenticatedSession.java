package com.friendlyeshop.order.auth.session;

import com.friendlyeshop.order.model.dto.in.SessionDetails;
import java.util.UUID;

public record AuthenticatedSession(UUID accountId, String email, String name) {

    public static AuthenticatedSession from(SessionDetails details) {
        return new AuthenticatedSession(details.id(), details.email(), details.name());
    }
}
