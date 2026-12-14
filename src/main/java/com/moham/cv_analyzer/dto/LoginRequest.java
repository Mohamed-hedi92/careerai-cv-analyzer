package com.moham.cv_analyzer.dto;

public record LoginRequest(
        String email,
        String password
) {
}