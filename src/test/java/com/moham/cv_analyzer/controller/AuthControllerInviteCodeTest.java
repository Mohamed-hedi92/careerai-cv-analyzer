package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.ratelimit.LoginAttemptGuard;
import com.moham.cv_analyzer.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@TestPropertySource(properties = "app.registration.invite-code=freunde-2026")
class AuthControllerInviteCodeTest {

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

    @Test
    void registrationWithoutOrWithAWrongCodeIsRefusedBeforeAnyAccountCheck() throws Exception {
        for (String body : new String[] {
                "{\"email\":\"max@example.com\",\"password\":\"ein-langes-passwort\"}",
                "{\"email\":\"max@example.com\",\"password\":\"ein-langes-passwort\",\"inviteCode\":\"falsch\"}"}) {
            mockMvc.perform(post("/api/auth/register").contentType("application/json").content(body))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").exists());
        }
        verifyNoInteractions(userService);
    }

    @Test
    void registrationWithTheRightCodeWorks() throws Exception {
        AppUser user = mock(AppUser.class);
        when(user.getId()).thenReturn(7L);
        when(user.getEmail()).thenReturn("max@example.com");
        when(userService.register("max@example.com", "ein-langes-passwort")).thenReturn(user);

        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(
                        "{\"email\":\"max@example.com\",\"password\":\"ein-langes-passwort\",\"inviteCode\":\" freunde-2026 \"}"))
                .andExpect(status().isCreated());
    }
}
