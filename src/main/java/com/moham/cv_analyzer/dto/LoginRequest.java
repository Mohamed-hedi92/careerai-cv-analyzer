package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Bitte gib E-Mail-Adresse und Passwort ein.")
        @Size(max = 255, message = "Die E-Mail-Adresse ist zu lang.")
        String email,

        @NotBlank(message = "Bitte gib E-Mail-Adresse und Passwort ein.")
        @Size(max = 200, message = "Das Passwort ist zu lang.")
        String password
) {
}
