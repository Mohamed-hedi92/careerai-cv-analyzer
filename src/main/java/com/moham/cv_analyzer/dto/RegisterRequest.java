package com.moham.cv_analyzer.dto;

public record RegisterRequest(
        String email,
        String password
) {
}