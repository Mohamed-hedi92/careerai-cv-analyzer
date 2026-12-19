package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.ChangePasswordRequest;
import com.moham.cv_analyzer.dto.DeleteAccountRequest;
import com.moham.cv_analyzer.ratelimit.LoginAttemptGuard;
import com.moham.cv_analyzer.service.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.NoSuchElementException;

/** The logged-in user's own account. Every path here requires a session. */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AccountService accountService;
    private final LoginAttemptGuard loginAttemptGuard;

    public AccountController(AccountService accountService, LoginAttemptGuard loginAttemptGuard) {
        this.accountService = accountService;
        this.loginAttemptGuard = loginAttemptGuard;
    }

    /**
     * Deletes the account and all its CV profiles, then ends the session.
     * A wrong password counts as a failed login, so this is no way around
     * the per-account login limit.
     */
    @DeleteMapping
    public ResponseEntity<Map<String, String>> delete(
            @Valid @RequestBody DeleteAccountRequest request,
            @AuthenticationPrincipal UserDetails userDetails,
            HttpServletRequest httpRequest
    ) {
        String email = userDetails.getUsername();
        long waitSeconds = loginAttemptGuard.secondsUntilAllowed(email);
        if (waitSeconds > 0) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(waitSeconds))
                    .body(Map.of("error", "Zu viele falsche Passwörter. Bitte versuche es in "
                            + waitSeconds + " Sekunden erneut."));
        }

        try {
            accountService.deleteAccount(email, request.password());
        } catch (AccountService.WrongPasswordException e) {
            loginAttemptGuard.recordFailure(email);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Dieses Konto gibt es nicht mehr."));
        }

        SecurityContextHolder.clearContext();
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ResponseEntity.ok(Map.of("message", "Dein Konto und alle Profile wurden gelöscht."));
    }

    /**
     * Sets a new password. A wrong current password counts as a failed
     * login, like for deleting the account.
     */
    @PostMapping("/password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        String email = userDetails.getUsername();
        long waitSeconds = loginAttemptGuard.secondsUntilAllowed(email);
        if (waitSeconds > 0) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(waitSeconds))
                    .body(Map.of("error", "Zu viele falsche Passwörter. Bitte versuche es in "
                            + waitSeconds + " Sekunden erneut."));
        }

        try {
            accountService.changePassword(email, request.currentPassword(), request.newPassword());
        } catch (AccountService.WrongPasswordException e) {
            loginAttemptGuard.recordFailure(email);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Dieses Konto gibt es nicht mehr."));
        }
        return ResponseEntity.ok(Map.of("message", "Dein Passwort wurde geändert."));
    }
}
