package com.moham.cv_analyzer.privacy;

import com.moham.cv_analyzer.model.CvProfileDraft;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PseudonymizerTest {

    private static final CvProfileDraft PROFILE = new CvProfileDraft(
            new CvProfileDraft.PersonalInfo("Max Muster", "max@example.com", "+49 151 23456789", "Bonn"),
            "Backend-Entwickler bei Beispiel GmbH",
            List.of("Java"),
            List.of(
                    new CvProfileDraft.Experience("Beispiel GmbH", "Entwickler", "05/2022", "11/2025",
                            List.of("REST-APIs mit Spring Boot"), List.of("Java")),
                    new CvProfileDraft.Experience("Freiberuflich", "Entwickler", "2020", "2022",
                            List.of(), List.of())),
            List.of(),
            List.of(new CvProfileDraft.Education("Muster-Hochschule", "Bachelor", "Informatik", "2015", "2019")),
            List.of(),
            List.of(),
            CvProfileDraft.ReviewStatus.CONFIRMED);

    @Test
    void replacesKnownValuesAndPutsThemBack() {
        Pseudonymizer privacy = new Pseudonymizer().addProfile(PROFILE);
        String text = "Max Muster aus Bonn arbeitete bei Beispiel GmbH und studierte an der Muster-Hochschule. "
                + "Kontakt: max@example.com, +49 151 23456789.";

        String masked = privacy.mask(text);

        assertThat(masked).doesNotContain("Max", "Muster", "Bonn", "Beispiel", "max@example.com", "23456789");
        assertThat(masked).contains("[NAME]", "[LOCATION]", "[EMPLOYER_1]", "[INSTITUTION_1]", "[EMAIL]", "[PHONE]");
        assertThat(privacy.unmask(masked)).isEqualTo(text);
    }

    @Test
    void theSameValueKeepsItsPlaceholder() {
        Pseudonymizer privacy = new Pseudonymizer().addProfile(PROFILE);

        assertThat(privacy.mask("Beispiel GmbH")).isEqualTo(privacy.mask("Beispiel GmbH"));
        assertThat(privacy.mask("Erst Beispiel GmbH, dann wieder Beispiel GmbH"))
                .isEqualTo("Erst [EMPLOYER_1], dann wieder [EMPLOYER_1]");
    }

    @Test
    void findsContactsAndAddressesInAnyText() {
        Pseudonymizer privacy = new Pseudonymizer();
        String cv = """
                Erika Beispiel
                Hauptstraße 12, 53111 Bonn
                Tel. 0228 123456789 · erika.beispiel@example.org
                linkedin.com/in/erika-beispiel
                Softwareentwicklerin 05/2022 - 11/2025, 2019 - 2021
                """;

        String masked = privacy.mask(cv);

        assertThat(masked).doesNotContain("Hauptstraße 12", "53111 Bonn", "0228 123456789",
                "erika.beispiel@example.org", "linkedin.com/in/erika-beispiel");
        // Dates are not phone numbers.
        assertThat(masked).contains("05/2022 - 11/2025", "2019 - 2021");
        assertThat(privacy.unmask(masked)).isEqualTo(cv);
    }

    @Test
    void namePartsAreMatchedAsWritten() {
        Pseudonymizer privacy = new Pseudonymizer().addName("Max Muster");

        assertThat(privacy.mask("Ein Team von max. 5 Personen")).isEqualTo("Ein Team von max. 5 Personen");
        assertThat(privacy.mask("MAX MUSTER")).isEqualTo("[NAME]");
        assertThat(privacy.mask("Herr Muster")).isEqualTo("Herr [NAME_PART_1]");
        assertThat(privacy.mask("asynchrone Messaging-Muster")).isEqualTo("asynchrone Messaging-Muster");
    }

    @Test
    void wordsThatNameNoOneStay() {
        Pseudonymizer privacy = new Pseudonymizer().addProfile(PROFILE);

        assertThat(privacy.mask("Freiberuflich tätig")).isEqualTo("Freiberuflich tätig");
    }

    @Test
    void unmaskToleratesCaseAndSpacesAndLeavesOtherBracketsAlone() {
        Pseudonymizer privacy = new Pseudonymizer().addProfile(PROFILE);
        privacy.mask("Max Muster");

        assertThat(privacy.unmask("Mit freundlichen Grüßen\n[ name ]")).isEqualTo("Mit freundlichen Grüßen\nMax Muster");
        assertThat(privacy.unmask("[MUST] [LANGUAGE] Deutsch")).isEqualTo("[MUST] [LANGUAGE] Deutsch");
    }

    @Test
    void profileTextsAreMaskedEverywhere() {
        Pseudonymizer privacy = new Pseudonymizer().addProfile(PROFILE);

        CvProfileDraft masked = ProfileTexts.map(PROFILE, privacy::mask);

        assertThat(masked.personalInfo().fullName()).isEqualTo("[NAME]");
        assertThat(masked.professionalSummary()).isEqualTo("Backend-Entwickler bei [EMPLOYER_1]");
        assertThat(masked.experiences().get(0).company()).isEqualTo("[EMPLOYER_1]");
        assertThat(masked.experiences().get(1).company()).isEqualTo("Freiberuflich");
        assertThat(masked.education().get(0).institution()).isEqualTo("[INSTITUTION_1]");
        assertThat(ProfileTexts.map(masked, privacy::unmask)).isEqualTo(PROFILE);
    }
}
