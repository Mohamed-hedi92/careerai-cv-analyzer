package com.moham.cv_analyzer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The letter as the user sees it in the editor (possibly edited), plus the
 * parts of the page the app adds around it. Name and contact details are
 * not taken from the request: they come from the confirmed profile.
 */
public record CoverLetterPdfRequest(
        @NotNull(message = "Bitte wähle ein CV-Profil.")
        Long cvProfileId,

        @NotBlank(message = "Das Anschreiben ist leer.")
        @Size(max = 12_000, message = "Das Anschreiben ist zu lang (max. 12.000 Zeichen).")
        String letter,

        @Size(max = 200, message = "Der Betreff ist zu lang (max. 200 Zeichen).")
        String subject,

        @Size(max = 100, message = "Der Ort ist zu lang (max. 100 Zeichen).")
        String place,

        @Pattern(regexp = "de|en", message = "Die Sprache muss 'de' oder 'en' sein.")
        String language
) {
}
