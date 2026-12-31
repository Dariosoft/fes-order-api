package com.friendlyeshop.order.auth.session;

import com.friendlyeshop.order.client.account.AccountApiClient;
import com.friendlyeshop.order.exception.UnauthorizedSessionException;
import com.friendlyeshop.order.model.dto.in.SessionDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

@Component
public class SessionResolver {

    private final AccountApiClient accountApiClient;

    public SessionResolver(AccountApiClient accountApiClient) {
        this.accountApiClient = accountApiClient;
    }

    public AuthenticatedSession resolve(String cookieHeader) {
        if (cookieHeader == null || cookieHeader.isBlank()) {
            throw new UnauthorizedSessionException("La sesión es obligatoria");
        }
        SessionDetails details = fetchSession(cookieHeader);
        if (!details.authenticated() || details.id() == null) {
            throw new UnauthorizedSessionException("La sesión no es válida");
        }
        return AuthenticatedSession.from(details);
    }

    private SessionDetails fetchSession(String cookieHeader) {
        try {
            SessionDetails details = accountApiClient.session(cookieHeader);
            if (details == null) {
                throw new UnauthorizedSessionException("La sesión no es válida");
            }
            return details;
        } catch (RestClientException exception) {
            throw new UnauthorizedSessionException("La sesión no es válida", exception);
        }
    }
}
