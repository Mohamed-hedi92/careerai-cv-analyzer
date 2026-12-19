package com.moham.cv_analyzer.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LoginSessionStrategyTest {

    @Test
    void loginGivesANewSessionIdAndDropsTheOldCsrfToken() {
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        SessionAuthenticationStrategy strategy = new SecurityConfig(null).sessionAuthenticationStrategy(repository);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        String sessionIdBefore = request.getSession(true).getId();
        // As in a real request: the browser sent this session's cookie.
        request.setRequestedSessionId(sessionIdBefore);
        request.setRequestedSessionIdValid(true);
        CsrfToken tokenBefore = repository.generateToken(request);
        repository.saveToken(tokenBefore, request, response);

        strategy.onAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("max@example.com", null, List.of()),
                request,
                response);

        assertThat(request.getSession(false).getId()).isNotEqualTo(sessionIdBefore);
        CsrfToken tokenAfter = repository.loadToken(request);
        // A new token is created lazily on the next use; the old one must be gone.
        if (tokenAfter != null) {
            assertThat(tokenAfter.getToken()).isNotEqualTo(tokenBefore.getToken());
        }
    }
}
