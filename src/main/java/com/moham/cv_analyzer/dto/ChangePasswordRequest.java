package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "Bitte gib dein aktuelles Passwort ein.")
        @Size(max = 200, message = "Das Passwort ist zu lang.")
        String currentPassword,

        @NotBlank(message = "Bitte gib ein neues Passwort ein.")
        @Size(max = 200, message = "Das Passwort ist zu lang.")
        String newPassword
) {
}
