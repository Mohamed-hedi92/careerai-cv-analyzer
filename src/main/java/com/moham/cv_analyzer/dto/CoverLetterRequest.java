package com.moham.cv_analyzer.dto;

import com.moham.cv_analyzer.requirements.JobRequirement;

import java.util.List;

/**
 * @param requirements optional, as returned by POST /api/job-requirements/extract
 */
public record CoverLetterRequest(
        Long cvProfileId,
        String jobAdvertisement,
        String language,
        List<JobRequirement> requirements
) {
}
