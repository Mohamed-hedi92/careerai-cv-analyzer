package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.ratelimit.LoginAttemptGuard;
import com.moham.cv_analyzer.service.EmailAlreadyRegisteredException;
import com.moham.cv_analyzer.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private AuthenticationManager authenticationManager;

    @MockitoBean
    private SecurityContextRepository securityContextRepository;

    @MockitoBean
    private SessionAuthenticationStrategy sessionAuthenticationStrategy;

    @MockitoBean
    private LoginAttemptGuard loginAttemptGuard;

    private static final String CREDENTIALS = """
            {"email":"max@example.com","password":"ein-langes-passwort"}
            """;

    @Test
    void registerReturns201() throws Exception {
        AppUser user = mock(AppUser.class);
        when(user.getId()).thenReturn(7L);
        when(user.getEmail()).thenReturn("max@example.com");
        when(userService.register("max@example.com", "ein-langes-passwort")).thenReturn(user);

        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(CREDENTIALS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("max@example.com"));
    }

    @Test
    void registerWithAnExistingAddressReturns409() throws Exception {
        when(userService.register("max@example.com", "ein-langes-passwort"))
                .thenThrow(new EmailAlreadyRegisteredException());

        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(CREDENTIALS))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Diese E-Mail-Adresse ist bereits registriert."));
    }

    @Test
    void registerWithoutPasswordIsRejectedBeforeTheService() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"email\":\"max@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bitte gib ein Passwort ein."))
                .andExpect(jsonPath("$.fields.password").value("Bitte gib ein Passwort ein."));

        verifyNoInteractions(userService);
    }

    @Test
    void registerRulesOfTheServiceComeBackAsJson() throws Exception {
        when(userService.register("max@example.com", "ein-langes-passwort"))
                .thenThrow(new IllegalArgumentException("Das Passwort muss mindestens 12 Zeichen enthalten."));

        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(CREDENTIALS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Das Passwort muss mindestens 12 Zeichen enthalten."));
    }

    @Test
    void loginWithWrongPasswordReturns401AsJson() throws Exception {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));

        mockMvc.perform(post("/api/auth/login").contentType("application/json").content(CREDENTIALS))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("E-Mail-Adresse oder Passwort ist falsch."));

        verify(loginAttemptGuard).recordFailure("max@example.com");
    }

    @Test
    void loginForABlockedAccountReturns429WithoutCheckingThePassword() throws Exception {
        when(loginAttemptGuard.secondsUntilAllowed("max@example.com")).thenReturn(120L);

        mockMvc.perform(post("/api/auth/login").contentType("application/json").content(CREDENTIALS))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "120"))
                .andExpect(jsonPath("$.error").exists());

        verifyNoInteractions(authenticationManager);
    }

    @Test
    void loginWithoutInputReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bitte gib E-Mail-Adresse und Passwort ein."));

        verifyNoInteractions(authenticationManager);
    }

    @Test
    void unreadableBodyReturns400AsJson() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType("application/json").content("{kein json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Die Anfrage konnte nicht gelesen werden."));
    }
}
