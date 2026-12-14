package com.moham.cv_analyzer.dto;

public record AuthResponse(
        Long id,
        String email,
        String message
) {
}