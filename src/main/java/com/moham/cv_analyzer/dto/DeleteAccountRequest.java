package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeleteAccountRequest(
        @NotBlank(message = "Bitte gib dein Passwort ein.")
        @Size(max = 200, message = "Das Passwort ist zu lang.")
        String password
) {
}
