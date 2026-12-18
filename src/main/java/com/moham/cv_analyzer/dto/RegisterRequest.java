package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Format and password rules are checked in UserService; here only presence and size. */
public record RegisterRequest(
        @NotBlank(message = "Bitte gib eine E-Mail-Adresse ein.")
        @Size(max = 255, message = "Die E-Mail-Adresse ist zu lang.")
        String email,

        @NotBlank(message = "Bitte gib ein Passwort ein.")
        @Size(max = 200, message = "Das Passwort ist zu lang.")
        String password,

        /** Required only when the server sets app.registration.invite-code. */
        @Size(max = 100, message = "Der Einladungscode ist zu lang.")
        String inviteCode
) {
    public RegisterRequest(String email, String password) {
        this(email, password, null);
    }
}
