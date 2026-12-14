package com.moham.cv_analyzer.dto;

public record CoverLetterRequest(
        Long cvProfileId,
        String jobAdvertisement,
        String language
) {
}