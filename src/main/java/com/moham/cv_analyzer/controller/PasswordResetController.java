package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.PasswordResetConfirmRequest;
import com.moham.cv_analyzer.dto.PasswordResetRequest;
import com.moham.cv_analyzer.i18n.ApiMessages;
import com.moham.cv_analyzer.service.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** "Forgot password": no session needed, rate limited per IP like the login. */
@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {

    static final String REQUEST_ANSWER =
            "Wenn es ein Konto mit dieser Adresse gibt, ist eine E-Mail mit einem Link unterwegs. "
                    + "Er gilt eine Stunde.";

    private final PasswordResetService passwordResetService;

    public PasswordResetController(PasswordResetService passwordResetService) {
        this.passwordResetService = passwordResetService;
    }

    /** Always the same answer, so the form does not tell who has an account. */
    @PostMapping("/request")
    public ResponseEntity<Map<String, String>> request(
            @Valid @RequestBody PasswordResetRequest request,
            HttpServletRequest httpRequest
    ) {
        passwordResetService.requestReset(request.email(), ApiMessages.wantsEnglish(httpRequest));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("message", REQUEST_ANSWER));
    }

    @PostMapping("/confirm")
    public ResponseEntity<Map<String, String>> confirm(@Valid @RequestBody PasswordResetConfirmRequest request) {
        try {
            passwordResetService.resetPassword(request.token(), request.password());
        } catch (PasswordResetService.InvalidResetTokenException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        return ResponseEntity.ok(Map.of("message", "Dein Passwort wurde geändert. Melde dich mit dem neuen an."));
    }
}
