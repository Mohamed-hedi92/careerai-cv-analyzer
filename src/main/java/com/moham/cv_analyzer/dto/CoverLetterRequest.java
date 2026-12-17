package com.moham.cv_analyzer.dto;

import com.moham.cv_analyzer.requirements.JobRequirement;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * @param requirements optional, as returned by POST /api/job-requirements/extract
 */
public record CoverLetterRequest(
        @NotNull(message = "Please choose a CV profile.")
        Long cvProfileId,

        @NotBlank(message = "Job advertisement must not be empty.")
        @Size(max = 10_000, message = "Job advertisement exceeds the maximum length.")
        String jobAdvertisement,

        @NotNull(message = "Language must be either 'de' or 'en'.")
        @Pattern(regexp = "de|en", message = "Language must be either 'de' or 'en'.")
        String language,

        @Size(max = 40, message = "Too many requirements (max. 40).")
        List<JobRequirement> requirements
) {
}
