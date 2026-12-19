package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetConfirmRequest(
        @NotBlank(message = "Der Link ist ungültig oder abgelaufen. Fordere einen neuen an.")
        @Size(max = 100, message = "Der Link ist ungültig oder abgelaufen. Fordere einen neuen an.")
        String token,

        @NotBlank(message = "Bitte gib ein Passwort ein.")
        @Size(max = 200, message = "Das Passwort ist zu lang.")
        String password
) {
}
