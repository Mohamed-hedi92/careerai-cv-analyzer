package com.moham.cv_analyzer.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoverLetterReviewTest {

    private static final String SOURCES = """
            {"skills":["Java","Spring Boot","PostgreSQL","JUnit"],
             "experiences":[{"company":"ISO Public Services","responsibilities":["Release-Zeit um 30 % verkürzt"]}]}
            Java-Entwickler (w/m/d) bei INFOLOG für die INFOLOG TAX SUITE. SQL-Datenbanken.
            """;

    @Test
    void replacesSpecialHyphensAndSpacesButKeepsDashes() {
        String text = "Java‑Entwicklung, CI/CD‐Pipelines, z. B. 2022–2025, Soft­ware";

        assertEquals(
                "Java-Entwicklung, CI/CD-Pipelines, z. B. 2022–2025, Software",
                CoverLetterReview.normalizeTypography(text)
        );
    }

    @Test
    void flagsPercentagesAndCountsThatAreNotInTheProfile() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Die Wartungszeit sank um 40 %, die Release-Zeit um 30 %. "
                        + "Ich habe über 50 Prozeduren migriert.",
                SOURCES
        );

        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("40 %"));
        assertTrue(warnings.get(1).contains("über 50"));
    }

    @Test
    void flagsProductAndCertificateNamesThatAreNotInProfileOrAd() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Für die INFOLOG TAX SUITE bringe ich Java, JUnit, PostgreSQL, "
                        + "SonarQube und ein ISTQB-Zertifikat mit. CI/CD und IT-Projekte kenne ich.",
                SOURCES
        );

        assertEquals(
                List.of(
                        "„SonarQube“ steht weder in deinem Profil noch in der Anzeige.",
                        "„ISTQB“ steht weder in deinem Profil noch in der Anzeige."
                ),
                warnings
        );
    }

    @Test
    void reportsNothingForADocumentedLetter() {
        assertTrue(CoverLetterReview.findUnsupportedClaims(
                "Bei ISO Public Services habe ich mit Java und Spring Boot gearbeitet.",
                SOURCES
        ).isEmpty());
    }

    @Test
    void reportsAnApproximatePercentageOnlyOnce() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Die Wartungszeit sank um rund 40 %.",
                SOURCES
        );

        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("40 %"));
    }
}
