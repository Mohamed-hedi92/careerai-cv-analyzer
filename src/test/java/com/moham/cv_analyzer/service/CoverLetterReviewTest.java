package com.moham.cv_analyzer.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoverLetterReviewTest {

    private static final String PROFILE = """
            {"skills":["Java","Spring Boot","PostgreSQL","JUnit"],
             "experiences":[{"company":"ISO Public Services","responsibilities":["Release-Zeit um 30 % verkürzt"]}]}
            """;

    private static final String AD = """
            Java-Entwickler (w/m/d) bei INFOLOG für die INFOLOG TAX SUITE. SQL-Datenbanken.
            Du bist bereit, Rufbereitschaften zu übernehmen und führst Code-Reviews durch.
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
                PROFILE,
                AD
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
                PROFILE,
                AD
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
                PROFILE,
                AD
        ).isEmpty());
    }

    @Test
    void reportsAnApproximatePercentageOnlyOnce() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Die Wartungszeit sank um rund 40 %.",
                PROFILE,
                AD
        );

        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("40 %"));
    }

    @Test
    void flagsOverstatedRoleAddedActivitiesAndCommitmentsEvenIfTheAdMentionsThem() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Bei ISO Public Services war ich maßgeblich an der Konzeption beteiligt. "
                        + "Mein Wissen teile ich in Code-Reviews und Workshops. "
                        + "Rufbereitschaften übernehme ich gern.",
                PROFILE,
                AD
        );

        assertEquals(
                List.of(
                        "„maßgeblich“: Stimmt deine Rolle so? Dein Profil sagt das nicht.",
                        "„Konzeption“: Stimmt deine Rolle so? Dein Profil sagt das nicht.",
                        "„Workshops“ steht nicht in deinem Profil.",
                        "„Code-Reviews“ steht nicht in deinem Profil.",
                        "„Rufbereitschaften“ ist eine Zusage in deinem Namen. "
                                + "Behalte sie nur, wenn du sie wirklich geben willst."
                ),
                warnings
        );
    }

    @Test
    void acceptsActivitiesAndCommitmentsThatTheProfileDocuments() {
        String profile = """
                {"responsibilities":["Workshops zu Clean Code geleitet","Teilnahme an der Rufbereitschaft"]}
                """;

        assertTrue(CoverLetterReview.findUnsupportedClaims(
                "Ich habe Workshops zu Clean Code geleitet und war Teil der Rufbereitschaft.",
                profile,
                AD
        ).isEmpty());
    }

    @Test
    void flagsGenericPhrases() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Ich bin überzeugt, dass ich mich nahtlos einfüge und gewinnbringend beitrage.",
                PROFILE,
                AD
        );

        assertEquals(3, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).startsWith("„Ich bin überzeugt“ klingt nach Floskel"));
    }

    @Test
    void flagsClaimsOfFitWithoutContent() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Diese Erfahrungen entsprechen den Anforderungen an die Entwicklung Ihrer Suite. "
                        + "Das befähigt mich, Querschnittsaufgaben zu übernehmen. "
                        + "Meine Arbeitsweise passt gut zu Ihrem Team.",
                PROFILE,
                AD
        );

        assertTrue(warnings.stream().anyMatch(
                w -> w.startsWith("„entsprechen den Anforderungen“ klingt nach Floskel")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(
                w -> w.startsWith("„befähigt mich“ klingt nach Floskel")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(
                w -> w.startsWith("„passt gut zu“ klingt nach Floskel")), warnings.toString());
    }

    @Test
    void returnsRevisableIssuesWithTheirKind() {
        List<CoverLetterReview.Issue> issues = CoverLetterReview.findRevisableIssues(
                "Ich war maßgeblich beteiligt, leite Workshops, übernehme Rufbereitschaften "
                        + "und bin überzeugt: Ich bin überzeugt, das passt nahtlos.",
                PROFILE
        );

        assertEquals(
                List.of(
                        new CoverLetterReview.Issue("maßgeblich", CoverLetterReview.IssueKind.ROLE),
                        new CoverLetterReview.Issue("Workshops", CoverLetterReview.IssueKind.ACTIVITY),
                        new CoverLetterReview.Issue("Rufbereitschaften", CoverLetterReview.IssueKind.COMMITMENT),
                        new CoverLetterReview.Issue("Ich bin überzeugt", CoverLetterReview.IssueKind.PHRASE),
                        new CoverLetterReview.Issue("nahtlos", CoverLetterReview.IssueKind.PHRASE),
                        new CoverLetterReview.Issue("und bin überzeugt", CoverLetterReview.IssueKind.PHRASE)
                ),
                issues
        );
    }

    @Test
    void flagsSelfPraiseWithoutEvidence() {
        List<String> warnings = CoverLetterReview.findUnsupportedClaims(
                "Das entspricht genau meinem beruflichen Schwerpunkt. Zwar fehlt mir Steuer-Erfahrung, "
                        + "doch ich habe Projekte gemacht und bin überzeugt, dass meine schnelle "
                        + "Auffassungsgabe hilft. Diese Erfahrungen zeigen das.",
                PROFILE,
                AD
        );

        for (String phrase : List.of("entspricht genau meinem", "und bin überzeugt",
                "schnelle Auffassungsgabe", "Diese Erfahrungen zeigen")) {
            assertTrue(warnings.stream().anyMatch(w -> w.startsWith("„" + phrase + "“ klingt nach Floskel")),
                    phrase + " in " + warnings);
        }
    }

    @Test
    void findsAPhraseRepeatedInTheNextParagraph() {
        String letter = "die Aufgabe reizt mich, weil ich RESTful Microservices mit Java und Spring Boot "
                + "im Enterprise-Umfeld entwickelt habe.\n\nBei der ISO Public Services GmbH war ich an "
                + "RESTful Microservices mit Java und Spring Boot im Enterprise-Umfeld beteiligt.";

        assertEquals(List.of("RESTful Microservices mit Java und Spring Boot im Enterprise-Umfeld"),
                CoverLetterReview.findRepeatedPhrases(letter));
        assertEquals("„RESTful Microservices mit Java und Spring Boot im Enterprise-Umfeld“ steht zweimal "
                        + "im Brief. Einmal reicht.",
                CoverLetterReview.repeatedPhraseWarning(
                        "RESTful Microservices mit Java und Spring Boot im Enterprise-Umfeld"));
    }

    @Test
    void shortOrDifferentPhrasesAreNotRepetitions() {
        assertEquals(List.of(), CoverLetterReview.findRepeatedPhrases(
                "Ich arbeite mit Java und Spring Boot. Später kam Java und Kotlin dazu. "
                        + "Mit freundlichen Grüßen. Mit freundlichen Grüßen."));
    }

    @Test
    void flagsResponsibilityWordingAndOverclaimedKnowledgeUnlessTheProfileSaysSo() {
        List<CoverLetterReview.Issue> issues = CoverLetterReview.findRevisableIssues(
                "Ich verantwortete das Frontend und bringe fundierte Kenntnisse mit.",
                PROFILE
        );
        assertEquals(
                List.of(
                        new CoverLetterReview.Issue("verantwortete", CoverLetterReview.IssueKind.ROLE),
                        new CoverLetterReview.Issue("fundierte Kenntnisse", CoverLetterReview.IssueKind.PHRASE)
                ),
                issues
        );

        assertTrue(CoverLetterReview.findRevisableIssues(
                "Eine verantwortungsvolle Systembetreuung ist mir wichtig.", PROFILE).isEmpty());

        assertTrue(CoverLetterReview.findRevisableIssues(
                "Ich war verantwortlich für das Release.",
                "{\"responsibilities\":[\"Verantwortlich für Releases\"]}"
        ).isEmpty());
    }

    @Test
    void removesASentenceThatRepeatsThePreviousOne() {
        String letter = """
                Sehr geehrte Damen und Herren,

                bei ISO habe ich über 50 komplexe PL/SQL-Prozeduren in wartbare Java-Komponenten migriert, was die Wartungszeit um rund 40 % reduzierte. Dort habe ich komplexe PL/SQL-Prozeduren in wartbare Java-Komponenten migriert, was die Wartungszeit um rund 40 % reduzierte. Die Deployment-Zeit sank um 60 %.

                Mit freundlichen Grüßen
                """;

        String cleaned = CoverLetterReview.removeRepeatedSentences(letter);

        assertEquals(letter.replace(" Dort habe ich komplexe PL/SQL-Prozeduren in wartbare Java-Komponenten "
                + "migriert, was die Wartungszeit um rund 40 % reduzierte.", ""), cleaned);
    }

    @Test
    void keepsDifferentSentencesShortRepeatsAndLayout() {
        String letter = """
                Ich habe Microservices mit Java und Spring Boot entwickelt.
                Ich habe Tests mit JUnit, Mockito und Cucumber geschrieben. z. B. Storybook nutze ich gern.

                Mit freundlichen Grüßen
                Max Muster
                Mit freundlichen Grüßen
                """;

        assertEquals(letter, CoverLetterReview.removeRepeatedSentences(letter));
    }

    @Test
    void flagsAgileMethodsUnlessTheProfileMentionsThem() {
        assertEquals(
                List.of(
                        new CoverLetterReview.Issue("agilen", CoverLetterReview.IssueKind.ACTIVITY),
                        new CoverLetterReview.Issue("Scrum-Team", CoverLetterReview.IssueKind.ACTIVITY)
                ),
                CoverLetterReview.findRevisableIssues("In einem agilen Umfeld habe ich im Scrum-Team gearbeitet.", PROFILE)
        );
        assertTrue(CoverLetterReview.findRevisableIssues(
                "Im Scrum-Team habe ich agil gearbeitet.",
                "{\"responsibilities\":[\"Agile Entwicklung im Scrum-Team\"]}"
        ).isEmpty());
    }
}
