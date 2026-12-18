
package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.AuthResponse;
import com.moham.cv_analyzer.dto.LoginRequest;
import com.moham.cv_analyzer.dto.RegisterRequest;
import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.service.EmailAlreadyRegisteredException;
import com.moham.cv_analyzer.service.UserService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import com.moham.cv_analyzer.ratelimit.LoginAttemptGuard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final LoginAttemptGuard loginAttemptGuard;
    private final byte[] inviteCode;

    public AuthController(
            UserService userService,
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            LoginAttemptGuard loginAttemptGuard,
            @Value("${app.registration.invite-code:}") String inviteCode
    ) {
        this.loginAttemptGuard = loginAttemptGuard;
        this.inviteCode = inviteCode == null || inviteCode.isBlank()
                ? null
                : inviteCode.trim().getBytes(StandardCharsets.UTF_8);
        this.userService = userService;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        // Closed beta: with a code configured, only people who got it can sign
        // up. Checked first, so strangers learn nothing about existing accounts.
        if (inviteCode != null && !inviteCodeMatches(request.inviteCode())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Der Einladungscode ist falsch. Frag die Person, die dich eingeladen hat."));
        }

        AppUser user = userService.register(
                request.email(),
                request.password()
        );

        AuthResponse response = new AuthResponse(
                user.getId(),
                user.getEmail(),
                "Registrierung erfolgreich."
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String email = request.email().trim().toLowerCase();
        long waitSeconds = loginAttemptGuard.secondsUntilAllowed(email);
        if (waitSeconds > 0) {
            return ResponseEntity
                    .status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(waitSeconds))
                    .body(Map.of("error", "Zu viele fehlgeschlagene Anmeldungen für dieses Konto. "
                            + "Bitte versuche es in " + waitSeconds + " Sekunden erneut."));
        }

        try {
            Authentication authentication =
                    authenticationManager.authenticate(
                            new UsernamePasswordAuthenticationToken(
                                    email,
                                    request.password()
                            )
                    );

            sessionAuthenticationStrategy.onAuthentication(
                    authentication,
                    httpRequest,
                    httpResponse
            );

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);

            securityContextRepository.saveContext(
                    context,
                    httpRequest,
                    httpResponse
            );

            return ResponseEntity.ok(
                    new AuthResponse(
                            null,
                            authentication.getName(),
                            "Login erfolgreich."
                    )
            );

        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();
            loginAttemptGuard.recordFailure(email);

            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "E-Mail-Adresse oder Passwort ist falsch."));
        }
    }

    /** Constant-time comparison: the response time says nothing about the code. */
    private boolean inviteCodeMatches(String given) {
        byte[] candidate = (given == null ? "" : given.trim()).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(inviteCode, candidate);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleValidationError(
            IllegalArgumentException exception
    ) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    public ResponseEntity<Map<String, String>> handleAlreadyRegistered(
            EmailAlreadyRegisteredException exception
    ) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthResponse> me() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.getPrincipal().equals("anonymousUser")) {

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return ResponseEntity.ok(
                new AuthResponse(
                        null,
                        authentication.getName(),
                        "Benutzer ist angemeldet."
                )
        );
    }
    @GetMapping("/csrf")
    public CsrfToken csrf(CsrfToken csrfToken) {
        csrfToken.getToken();
        return csrfToken;
    }
}
