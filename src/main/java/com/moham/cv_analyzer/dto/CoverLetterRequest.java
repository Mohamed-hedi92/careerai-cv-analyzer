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
        @NotNull(message = "Bitte wähle ein CV-Profil.")
        Long cvProfileId,

        @NotBlank(message = "Bitte füge die Stellenanzeige ein.")
        @Size(max = 10_000, message = "Die Stellenanzeige ist zu lang (max. 10.000 Zeichen).")
        String jobAdvertisement,

        @NotNull(message = "Die Sprache muss 'de' oder 'en' sein.")
        @Pattern(regexp = "de|en", message = "Die Sprache muss 'de' oder 'en' sein.")
        String language,

        @Size(max = 40, message = "Zu viele Anforderungen (max. 40).")
        List<JobRequirement> requirements
) {
}
