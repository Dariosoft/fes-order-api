package com.friendlyeshop.order.auth.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.client.account.AccountApiClient;
import com.friendlyeshop.order.exception.UnauthorizedSessionException;
import com.friendlyeshop.order.model.dto.in.SessionDetails;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

class SessionResolverTest {

    private final AccountApiClient accountApiClient = mock(AccountApiClient.class);

    private SessionResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new SessionResolver(accountApiClient);
    }

    @Test
    void rejectsMissingCookieWithoutCallingAccountApi() {
        assertThatThrownBy(() -> resolver.resolve(null))
                .isInstanceOf(UnauthorizedSessionException.class);
        verifyNoInteractions(accountApiClient);
    }

    @Test
    void rejectsBlankCookieWithoutCallingAccountApi() {
        assertThatThrownBy(() -> resolver.resolve("   "))
                .isInstanceOf(UnauthorizedSessionException.class);
        verifyNoInteractions(accountApiClient);
    }

    @Test
    void rejectsUnauthenticatedSession() {
        when(accountApiClient.session("cookie")).thenReturn(
                new SessionDetails(false, null, null, null));

        assertThatThrownBy(() -> resolver.resolve("cookie"))
                .isInstanceOf(UnauthorizedSessionException.class);
    }

    @Test
    void rejectsInvalidSessionResponse() {
        when(accountApiClient.session("cookie")).thenThrow(new RestClientException("bad"));

        assertThatThrownBy(() -> resolver.resolve("cookie"))
                .isInstanceOf(UnauthorizedSessionException.class);
    }

    @Test
    void rejectsNullSessionResponse() {
        when(accountApiClient.session("cookie")).thenReturn(null);

        assertThatThrownBy(() -> resolver.resolve("cookie"))
                .isInstanceOf(UnauthorizedSessionException.class);
    }

    @Test
    void resolvesAuthenticatedSessionUsingIdAsAccountId() {
        UUID accountId = UUID.randomUUID();
        when(accountApiClient.session("cookie")).thenReturn(
                new SessionDetails(true, accountId, "buyer@example.com", "Buyer"));

        AuthenticatedSession session = resolver.resolve("cookie");

        assertThat(session.accountId()).isEqualTo(accountId);
        assertThat(session.name()).isEqualTo("Buyer");
        assertThat(session.email()).isEqualTo("buyer@example.com");
    }
}
