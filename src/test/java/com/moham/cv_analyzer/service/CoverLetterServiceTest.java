package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.llm.LlmChatClient;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.requirements.JobRequirement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CoverLetterServiceTest {

    @Mock
    private CvProfileService cvProfileService;

    @Mock
    private LlmChatClient llmChatClient;

    private CoverLetterService coverLetterService;

    @BeforeEach
    void setUp() {
        // Correction round and fact check off: these tests cover generation only.
        coverLetterService = service(false, false);
    }

    @Test
    void shouldRejectNullCvProfileId() {
        assertThrows(
                IllegalArgumentException.class,
                () -> coverLetterService.generate(
                        null,
                        "user@example.com",
                        "Java Developer",
                        "de",
                        null
                )
        );

        verifyNoInteractions(cvProfileService);
    }

    @Test
    void shouldRejectEmptyJobAdvertisement() {
        assertThrows(
                IllegalArgumentException.class,
                () -> coverLetterService.generate(
                        1L,
                        "user@example.com",
                        " ",
                        "de",
                        null
                )
        );

        verifyNoInteractions(cvProfileService);
    }

    @Test
    void shouldRejectJobAdvertisementExceedingMaximumLength() {
        String jobAdvertisement = "A".repeat(10001);

        assertThrows(
                IllegalArgumentException.class,
                () -> coverLetterService.generate(
                        1L,
                        "user@example.com",
                        jobAdvertisement,
                        "de",
                        null
                )
        );

        verifyNoInteractions(cvProfileService);
    }

    @Test
    void shouldRejectUnsupportedLanguage() {
        assertThrows(
                IllegalArgumentException.class,
                () -> coverLetterService.generate(
                        1L,
                        "user@example.com",
                        "Java Developer",
                        "fr",
                        null
                )
        );

        verifyNoInteractions(cvProfileService);
    }

    @Test
    void shouldRejectUnconfirmedCvProfile() {
        when(cvProfileService.getConfirmedProfile(
                1L,
                "user@example.com"
        )).thenThrow(
                new CvProfileNotConfirmedException(
                        "CV profile is not confirmed."
                )
        );

        assertThrows(
                CvProfileNotConfirmedException.class,
                () -> coverLetterService.generate(
                        1L,
                        "user@example.com",
                        "Java Developer",
                        "de",
                        null
                )
        );

        verify(cvProfileService).getConfirmedProfile(
                1L,
                "user@example.com"
        );
    }

    @Test
    void personalDataGoesOutAsPlaceholdersAndComesBackInTheLetter() {
        CvProfileDraft profile = new CvProfileDraft(
                new CvProfileDraft.PersonalInfo("Max Muster", "max@example.com", "+49 151 23456789", "Bonn"),
                "Java-Backend-Entwickler",
                List.of("Java", "Spring Boot"),
                List.of(new CvProfileDraft.Experience("Beispiel GmbH", "Entwickler", "2022", "2025",
                        List.of("REST-APIs mit Spring Boot entwickelt"), List.of("Java"))),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                CvProfileDraft.ReviewStatus.CONFIRMED
        );
        when(cvProfileService.getConfirmedProfile(1L, "user@example.com")).thenReturn(profile);

        ArgumentCaptor<String> userMessage = ArgumentCaptor.forClass(String.class);
        when(llmChatClient.complete(anyString(), userMessage.capture(), eq(0.3), eq(4096), eq(false)))
                .thenReturn("Bei [EMPLOYER_1] habe ich REST-APIs mit Spring Boot entwickelt.\n\n"
                        + "Mit freundlichen Grüßen\n[NAME]");

        CoverLetterService.CoverLetterResult result = coverLetterService.generate(
                1L, "user@example.com", "Java-Entwickler (m/w/d)", "de", null);

        String sent = userMessage.getValue();
        assertFalse(sent.contains("Max Muster"));
        assertFalse(sent.contains("max@example.com"));
        assertFalse(sent.contains("23456789"));
        assertFalse(sent.contains("Beispiel GmbH"));
        assertTrue(sent.contains("[EMPLOYER_1]"));
        assertTrue(result.coverLetter().contains("Bei Beispiel GmbH habe ich"));
        assertTrue(result.coverLetter().endsWith("Max Muster"));
        assertFalse(result.coverLetter().contains("["));
    }

    @Test
    void shouldSendRequirementsAndReturnReviewedLetter() {
        CvProfileDraft profile = new CvProfileDraft(
                new CvProfileDraft.PersonalInfo("Max Muster", "max@example.com", null, "Bonn"),
                "Java-Backend-Entwickler",
                List.of("Java", "Spring Boot", "PostgreSQL"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                CvProfileDraft.ReviewStatus.CONFIRMED
        );
        when(cvProfileService.getConfirmedProfile(1L, "user@example.com")).thenReturn(profile);

        ArgumentCaptor<String> userMessage = ArgumentCaptor.forClass(String.class);
        when(llmChatClient.complete(anyString(), userMessage.capture(), eq(0.3), eq(4096), eq(false)))
                .thenReturn("Bei INFOLOG reizt mich die Java\u2011Entwicklung. Die Wartungszeit sank um 40 %. "
                        + "Mein ISTQB-Zertifikat hilft beim Testen mit Spring Boot.");

        List<JobRequirement> requirements = List.of(new JobRequirement(
                "Deutsch mindestens C1",
                JobRequirement.Priority.MUST,
                JobRequirement.Category.LANGUAGE,
                "mindestens C1-Level"
        ));

        CoverLetterService.CoverLetterResult result = coverLetterService.generate(
                1L,
                "user@example.com",
                "Java-Entwickler (w/m/d) bei INFOLOG",
                "de",
                requirements
        );

        assertTrue(userMessage.getValue().contains("## KEY REQUIREMENTS FROM THE JOB ADVERTISEMENT"));
        assertTrue(userMessage.getValue().contains("- [MUST] [LANGUAGE] Deutsch mindestens C1"));

        assertTrue(result.coverLetter().contains("Java-Entwicklung"));
        assertFalse(result.coverLetter().contains("\u2011"));
        assertEquals(2, result.warnings().size(), result.warnings().toString());
        assertTrue(result.warnings().get(0).contains("40 %"));
        assertTrue(result.warnings().get(1).contains("ISTQB"));
    }

    @Test
    void shouldOmitRequirementSectionWithoutRequirements() {
        assertFalse(CoverLetterService.buildUserMessage("de", "{}", "Java", List.of())
                .contains("KEY REQUIREMENTS"));
    }

    @Test
    void shouldRejectTooManyRequirements() {
        List<JobRequirement> tooMany = java.util.stream.IntStream.range(0, 41)
                .mapToObj(i -> new JobRequirement("R" + i, JobRequirement.Priority.MUST,
                        JobRequirement.Category.OTHER, "R" + i))
                .toList();

        assertThrows(
                IllegalArgumentException.class,
                () -> coverLetterService.generate(1L, "user@example.com", "Java", "de", tooMany)
        );

        verifyNoInteractions(cvProfileService, llmChatClient);
    }

    private CoverLetterService service(boolean revision, boolean factCheck) {
        return new CoverLetterService(
                cvProfileService,
                llmChatClient,
                new CoverLetterRefiner(llmChatClient, 4096, 4096, revision, factCheck),
                4096
        );
    }

    private void givenConfirmedProfile() {
        CvProfileDraft profile = new CvProfileDraft(
                new CvProfileDraft.PersonalInfo("Max Muster", "max@example.com", null, "Bonn"),
                "Java-Backend-Entwickler",
                List.of("Java", "Spring Boot", "PostgreSQL"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                CvProfileDraft.ReviewStatus.CONFIRMED
        );
        when(cvProfileService.getConfirmedProfile(1L, "user@example.com")).thenReturn(profile);
    }

    private static final String FILLER =
            " Ich entwickle seit Jahren Backend-Services mit Java, Spring Boot und PostgreSQL."
                    + " Die Arbeit an stabilen Schnittstellen gehört für mich zum Alltag.";

    private static final String DRAFT =
            "Ich war maßgeblich an der Migration beteiligt. Rufbereitschaften übernehme ich gern." + FILLER;

    private static final String REVISED =
            "Ich habe an der Migration mitgearbeitet." + FILLER;

    @Test
    void revisesFlaggedWordingAndReportsCorrections() {
        givenConfirmedProfile();
        CoverLetterService withRevision = service(true, false);
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(DRAFT);
        ArgumentCaptor<String> revisionMessage = ArgumentCaptor.forClass(String.class);
        when(llmChatClient.complete(eq(CoverLetterRefiner.REVISION_PROMPT), revisionMessage.capture(),
                eq(0.2), eq(4096), eq(true))).thenReturn("""
                {"replacements":[{"id":1,"text":"Ich habe an der Migration mitgearbeitet."},{"id":2,"text":""}]}
                """);

        CoverLetterService.CoverLetterResult result =
                withRevision.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        assertEquals(REVISED, result.coverLetter());
        assertEquals(List.of("maßgeblich", "Rufbereitschaften"), result.corrections());
        assertTrue(result.warnings().isEmpty(), result.warnings().toString());
        assertTrue(revisionMessage.getValue().contains("problems: [ROLE] maßgeblich"));
        assertTrue(revisionMessage.getValue().contains("problems: [COMMITMENT] Rufbereitschaften"));
    }

    @Test
    void skipsRevisionWhenNothingIsFlagged() {
        givenConfirmedProfile();
        CoverLetterService withRevision = service(true, false);
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(FILLER.trim());

        CoverLetterService.CoverLetterResult result =
                withRevision.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        assertEquals(FILLER.trim(), result.coverLetter());
        assertTrue(result.corrections().isEmpty());
        verify(llmChatClient, times(1)).complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean());
    }

    @Test
    void keepsSentenceWhenReplacementHasNewProblems() {
        givenConfirmedProfile();
        CoverLetterService withRevision = service(true, false);
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(DRAFT);
        when(llmChatClient.complete(eq(CoverLetterRefiner.REVISION_PROMPT), anyString(),
                eq(0.2), eq(4096), eq(true))).thenReturn("""
                {"replacements":[{"id":1,"text":"Ich war federführend an der Migration beteiligt."}]}
                """);

        CoverLetterService.CoverLetterResult result =
                withRevision.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        assertEquals(DRAFT, result.coverLetter());
        assertTrue(result.corrections().isEmpty());
        assertEquals(2, result.warnings().size(), result.warnings().toString());
    }

    @Test
    void keepsDraftWhenRevisionIsUnavailable() {
        givenConfirmedProfile();
        CoverLetterService withRevision = service(true, false);
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(DRAFT);
        when(llmChatClient.complete(eq(CoverLetterRefiner.REVISION_PROMPT), anyString(),
                eq(0.2), eq(4096), eq(true)))
                .thenThrow(new LlmUnavailableException("down", null));

        CoverLetterService.CoverLetterResult result =
                withRevision.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        assertEquals(DRAFT, result.coverLetter());
        assertTrue(result.corrections().isEmpty());
        assertTrue(result.warnings().contains("Die automatische Korrektur war gerade nicht möglich. "
                + "Die markierten Stellen stehen deshalb noch im Text."), result.warnings().toString());
    }

    @Test
    void addsGroundedFactCheckFindingsAsWarnings() {
        givenConfirmedProfile();
        CoverLetterService withFactCheck = service(false, true);
        String letter = "Die Wartungszeit sank um 40 %. "
                + "Ich habe eng mit asynchronen Kommunikationsmustern gearbeitet." + FILLER;
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(letter);
        when(llmChatClient.complete(eq(CoverLetterRefiner.FACT_CHECK_PROMPT), anyString(),
                eq(0.0), eq(4096), eq(true))).thenReturn("""
                {"unsupported":[
                  {"quote":"eng mit asynchronen Kommunikationsmustern gearbeitet"},
                  {"quote":"Die Wartungszeit sank um 40 %"},
                  {"quote":"Kafka-Experte"}
                ]}
                """);

        CoverLetterService.CoverLetterResult result =
                withFactCheck.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        assertEquals(
                List.of(
                        "„40 %“ steht nicht in deinem Profil.",
                        "„eng mit asynchronen Kommunikationsmustern gearbeitet“: "
                                + "Dafür gibt es in deinem Profil keinen Beleg."
                ),
                result.warnings()
        );
    }

    @Test
    void saysSoWhenFactCheckCouldNotRun() {
        givenConfirmedProfile();
        CoverLetterService withFactCheck = service(false, true);
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(FILLER.trim());
        when(llmChatClient.complete(eq(CoverLetterRefiner.FACT_CHECK_PROMPT), anyString(),
                eq(0.0), eq(4096), eq(true))).thenReturn("not json");

        CoverLetterService.CoverLetterResult result =
                withFactCheck.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).startsWith("Die zusätzliche Faktenprüfung war gerade nicht möglich."));
    }

    @Test
    void factCheckFindingsGoIntoTheCorrectionRound() {
        givenConfirmedProfile();
        CoverLetterService full = service(true, true);
        String draft = "Ich habe asynchrone Messaging-Muster umgesetzt." + FILLER;
        String revised = "Ich habe Services umgesetzt." + FILLER;
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(draft);
        when(llmChatClient.complete(eq(CoverLetterRefiner.FACT_CHECK_PROMPT), anyString(),
                eq(0.0), eq(4096), eq(true))).thenReturn("{\"unsupported\":[{\"quote\":\"asynchrone Messaging-Muster umgesetzt\"}]}");
        ArgumentCaptor<String> revisionMessage = ArgumentCaptor.forClass(String.class);
        when(llmChatClient.complete(eq(CoverLetterRefiner.REVISION_PROMPT), revisionMessage.capture(),
                eq(0.2), eq(4096), eq(true))).thenReturn("""
                {"replacements":[{"id":1,"text":"Ich habe Services umgesetzt."}]}
                """);

        CoverLetterService.CoverLetterResult result =
                full.generate(1L, "user@example.com", "Java-Entwickler in agilen Teams", "de", null);

        assertTrue(revisionMessage.getValue().contains("problems: [UNSUPPORTED] asynchrone Messaging-Muster umgesetzt"));
        assertEquals(revised, result.coverLetter());
        assertEquals(List.of("asynchrone Messaging-Muster umgesetzt"), result.corrections());
        assertTrue(result.warnings().isEmpty(), result.warnings().toString());
    }

    @Test
    void unsupportedPassageThatSurvivesTheRevisionBecomesAWarning() {
        givenConfirmedProfile();
        CoverLetterService full = service(true, true);
        String draft = "Ich habe asynchrone Messaging-Muster umgesetzt. Ich war maßgeblich beteiligt." + FILLER;
        String revised = "Ich habe asynchrone Messaging-Muster umgesetzt. Ich war beteiligt." + FILLER;
        when(llmChatClient.complete(anyString(), anyString(), eq(0.3), eq(4096), eq(false))).thenReturn(draft);
        when(llmChatClient.complete(eq(CoverLetterRefiner.FACT_CHECK_PROMPT), anyString(),
                eq(0.0), eq(4096), eq(true))).thenReturn("""
                {"unsupported":[{"quote":"asynchrone Messaging-Muster umgesetzt"},{"quote":"Ich war maßgeblich beteiligt"}]}
                """);
        when(llmChatClient.complete(eq(CoverLetterRefiner.REVISION_PROMPT), anyString(),
                eq(0.2), eq(4096), eq(true))).thenReturn("""
                {"replacements":[{"id":2,"text":"Ich war beteiligt."}]}
                """);

        CoverLetterService.CoverLetterResult result =
                full.generate(1L, "user@example.com", "Java-Entwickler", "de", null);

        // "maßgeblich" was already a rule finding, so the overlapping quote is not sent twice.
        assertEquals(List.of("maßgeblich"), result.corrections());
        assertEquals(
                List.of("„asynchrone Messaging-Muster umgesetzt“: Dafür gibt es in deinem Profil keinen Beleg."),
                result.warnings()
        );
    }

    private static CvProfileDraft profileWithDegreeAndLanguages() {
        return new CvProfileDraft(
                new CvProfileDraft.PersonalInfo("Max Muster", null, null, "Bonn"),
                null,
                List.of("Java"),
                List.of(),
                List.of(),
                List.of(new CvProfileDraft.Education("Université de Carthage", "Bachelor",
                        "Angewandte Wirtschaftsinformatik", "2012", "2015")),
                List.of(),
                List.of(new CvProfileDraft.Language("Deutsch", "C1"),
                        new CvProfileDraft.Language("Englisch", "verhandlungssicher"),
                        new CvProfileDraft.Language("Arabisch", "Muttersprache")),
                CvProfileDraft.ReviewStatus.CONFIRMED
        );
    }

    private static final List<JobRequirement> DEGREE_AND_GERMAN = List.of(
            new JobRequirement("abgeschlossenes Studium der Informatik oder vergleichbare Qualifikation",
                    JobRequirement.Priority.MUST, JobRequirement.Category.EDUCATION, "Studium"),
            new JobRequirement("Deutsch fließend (C1)",
                    JobRequirement.Priority.MUST, JobRequirement.Category.LANGUAGE, "Deutsch"));

    @Test
    void reportsRequiredDegreeAndLanguageMissingFromTheLetter() {
        assertEquals(
                List.of(
                        "Die Anzeige verlangt einen Abschluss, aber dein Abschluss steht nicht im Brief.",
                        "Die Anzeige verlangt Deutsch, aber deine Kenntnisse stehen nicht im Brief."
                ),
                CoverLetterService.missingRequiredFacts(
                        "Ich habe Microservices mit Java entwickelt.", profileWithDegreeAndLanguages(), DEGREE_AND_GERMAN)
        );
    }

    @Test
    void acceptsDegreeAndLanguageInOtherWordForms() {
        assertTrue(CoverLetterService.missingRequiredFacts(
                "Mein Bachelor-Studium der Wirtschaftsinformatik habe ich abgeschlossen. "
                        + "Meine Deutschkenntnisse liegen auf C1-Niveau.",
                profileWithDegreeAndLanguages(),
                DEGREE_AND_GERMAN
        ).isEmpty());
    }

    @Test
    void checksNothingWithoutRequirementsOrForOptionalOnes() {
        assertTrue(CoverLetterService.missingRequiredFacts(
                "Java.", profileWithDegreeAndLanguages(), List.of()).isEmpty());
        assertTrue(CoverLetterService.missingRequiredFacts(
                "Java.", profileWithDegreeAndLanguages(), List.of(new JobRequirement("Englisch B2",
                        JobRequirement.Priority.NICE_TO_HAVE, JobRequirement.Category.LANGUAGE, "Englisch"))).isEmpty());
    }
}
