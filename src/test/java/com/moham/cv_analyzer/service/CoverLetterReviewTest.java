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
                        new CoverLetterReview.Issue("nahtlos", CoverLetterReview.IssueKind.PHRASE)
                ),
                issues
        );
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
                "Ich war verantwortlich für das Release.",
                "{\"responsibilities\":[\"Verantwortlich für Releases\"]}"
        ).isEmpty());
    }
}
