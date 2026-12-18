package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.DeleteAccountRequest;
import com.moham.cv_analyzer.ratelimit.LoginAttemptGuard;
import com.moham.cv_analyzer.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountControllerTest {

    private final AccountService accountService = mock(AccountService.class);
    private final LoginAttemptGuard guard = mock(LoginAttemptGuard.class);
    private final AccountController controller = new AccountController(accountService, guard);
    private final UserDetails user = User.withUsername("max@example.com").password("x").roles("USER").build();

    @Test
    void deletingEndsTheSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);

        assertEquals(200, controller.delete(new DeleteAccountRequest("pw"), user, request).getStatusCode().value());

        verify(accountService).deleteAccount("max@example.com", "pw");
        assertTrue(session.isInvalid());
    }

    @Test
    void aWrongPasswordCountsAsAFailedLoginAndKeepsTheSession() {
        doThrow(new AccountService.WrongPasswordException()).when(accountService).deleteAccount(anyString(), anyString());
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);

        assertEquals(403, controller.delete(new DeleteAccountRequest("falsch"), user, request).getStatusCode().value());

        verify(guard).recordFailure("max@example.com");
        assertFalse(session.isInvalid());
    }

    @Test
    void aBlockedAccountCannotTryPasswordsHere() {
        when(guard.secondsUntilAllowed("max@example.com")).thenReturn(60L);

        assertEquals(429, controller.delete(new DeleteAccountRequest("pw"), user, new MockHttpServletRequest())
                .getStatusCode().value());

        verify(accountService, never()).deleteAccount(anyString(), anyString());
    }
}
