package com.moham.cv_analyzer.dto;

import com.moham.cv_analyzer.model.CvProfileDraft;

import java.time.Instant;

/**
 * One entry of the profile list. Carries only what the list needs, not the
 * full CV, so listing stays cheap and exposes no more data than necessary.
 *
 * @param fullName     name from the profile, or {@code null} if it is missing
 *                     or the stored profile cannot be read
 * @param reviewStatus {@code null} if the stored profile cannot be read
 */
public record CvProfileSummary(
        Long id,
        Instant createdAt,
        String fullName,
        CvProfileDraft.ReviewStatus reviewStatus
) {
}
