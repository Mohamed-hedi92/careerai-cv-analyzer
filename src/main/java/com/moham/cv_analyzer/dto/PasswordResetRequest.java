package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetRequest(
        @NotBlank(message = "Bitte gib eine E-Mail-Adresse ein.")
        @Size(max = 255, message = "Die E-Mail-Adresse ist zu lang.")
        String email
) {
}
