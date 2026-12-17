package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.llm.LlmChatClient;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CoverLetterRefinerTest {

    private static final String LETTER = """
            Ich habe über 50 PL/SQL-Prozeduren nach Java migriert.
            Ich habe eng mit asynchronen Kommunikationsmustern gearbeitet.
            Meine schnelle Auffassungsgabe hilft mir dabei.
            """;

    @Test
    void keepsOnlyQuotesThatOccurInTheLetter() throws Exception {
        List<String> quotes = CoverLetterRefiner.groundedQuotesFromJson("""
                {"unsupported":[
                  {"quote":"eng mit asynchronen   Kommunikationsmustern gearbeitet."},
                  {"quote":"Kafka produktiv betrieben"},
                  {"quote":"schnelle Auffassungsgabe"},
                  {"quote":"schnelle Auffassungsgabe"},
                  {"quote":"ab"},
                  {"quote":null},
                  null
                ]}
                """, LETTER);

        assertEquals(
                List.of("eng mit asynchronen Kommunikationsmustern gearbeitet.", "schnelle Auffassungsgabe"),
                quotes
        );
    }

    @Test
    void ignoresQuoteCharactersAndCase() throws Exception {
        List<String> quotes = CoverLetterRefiner.groundedQuotesFromJson(
                "{\"unsupported\":[{\"quote\":\"„Meine SCHNELLE Auffassungsgabe“\"}]}", LETTER);

        assertEquals(1, quotes.size());
    }

    @Test
    void returnsAtMostMaxFindings() throws Exception {
        StringBuilder json = new StringBuilder("{\"unsupported\":[");
        StringBuilder letter = new StringBuilder();
        for (int i = 0; i < CoverLetterRefiner.MAX_FINDINGS + 3; i++) {
            letter.append("Satz Nummer ").append(i).append(" erfunden. ");
            json.append(i == 0 ? "" : ",").append("{\"quote\":\"Satz Nummer ").append(i).append(" erfunden\"}");
        }
        json.append("]}");

        assertEquals(CoverLetterRefiner.MAX_FINDINGS,
                CoverLetterRefiner.groundedQuotesFromJson(json.toString(), letter.toString()).size());
    }

    @Test
    void handlesAnswerWithoutList() throws Exception {
        assertTrue(CoverLetterRefiner.groundedQuotesFromJson("{}", LETTER).isEmpty());
    }

    @Test
    void doesNothingWhenSwitchedOff() {
        LlmChatClient client = mock(LlmChatClient.class);
        CoverLetterRefiner refiner = new CoverLetterRefiner(client, 4096, 4096, false, false);

        assertSame(LETTER, refiner.revise(LETTER, "{}", List.of(
                new CoverLetterReview.Issue("maßgeblich", CoverLetterReview.IssueKind.ROLE))));
        CoverLetterRefiner.FactCheck check = refiner.findUnsupportedStatements(LETTER, "{}");
        assertTrue(check.completed());
        assertTrue(check.quotes().isEmpty());
        verifyNoInteractions(client);
    }

    private static CoverLetterRefiner refinerWithRecordedSleeps(LlmChatClient client, List<Long> sleeps) {
        CoverLetterRefiner refiner = new CoverLetterRefiner(client, 4096, 4096, true, true);
        refiner.sleeper = sleeps::add;
        return refiner;
    }

    @Test
    void retriesOnceAfterTheProvidersWaitTime() {
        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean()))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit", 2.2))
                .thenReturn("{\"unsupported\":[{\"quote\":\"schnelle Auffassungsgabe\"}]}");
        List<Long> sleeps = new ArrayList<>();

        CoverLetterRefiner.FactCheck check =
                refinerWithRecordedSleeps(client, sleeps).findUnsupportedStatements(LETTER, "{}");

        assertTrue(check.completed());
        assertEquals(List.of("schnelle Auffassungsgabe"), check.quotes());
        assertEquals(List.of(2700L), sleeps);
        verify(client, times(2)).complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean());
    }

    @Test
    void doesNotWaitForLongOrUnknownRetryAfter() {
        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean()))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit", 120.0))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit"));
        List<Long> sleeps = new ArrayList<>();
        CoverLetterRefiner refiner = refinerWithRecordedSleeps(client, sleeps);

        assertTrue(!refiner.findUnsupportedStatements(LETTER, "{}").completed());
        assertTrue(!refiner.findUnsupportedStatements(LETTER, "{}").completed());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void anyFailureSkipsTheStepInsteadOfFailingTheLetter() {
        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean()))
                .thenThrow(new IllegalStateException("Der KI-Dienst hat eine leere Antwort geliefert."));
        CoverLetterRefiner refiner = refinerWithRecordedSleeps(client, new ArrayList<>());

        assertTrue(!refiner.findUnsupportedStatements(LETTER, "{}").completed());
        assertSame(LETTER, refiner.revise(LETTER, "{}", List.of(
                new CoverLetterReview.Issue("maßgeblich", CoverLetterReview.IssueKind.ROLE))));
    }

    private static final String DRAFT = """
            Sehr geehrte Damen und Herren,

            ich war maßgeblich an der Migration von PL/SQL-Prozeduren beteiligt. Rufbereitschaften übernehme ich gern.

            Ich habe einen Bachelor in Wirtschaftsinformatik und spreche Deutsch auf C1-Niveau.
            """;

    private static final List<CoverLetterReview.Issue> ISSUES = List.of(
            new CoverLetterReview.Issue("maßgeblich", CoverLetterReview.IssueKind.ROLE),
            new CoverLetterReview.Issue("Rufbereitschaften", CoverLetterReview.IssueKind.COMMITMENT));

    private static List<CoverLetterRefiner.FlaggedSentence> flagged() {
        return CoverLetterRefiner.flaggedSentences(DRAFT, ISSUES);
    }

    @Test
    void findsTheSentencesWithFlaggedPassages() {
        assertEquals(
                List.of(
                        new CoverLetterRefiner.FlaggedSentence(
                                "ich war maßgeblich an der Migration von PL/SQL-Prozeduren beteiligt.",
                                List.of("[ROLE] maßgeblich")),
                        new CoverLetterRefiner.FlaggedSentence(
                                "Rufbereitschaften übernehme ich gern.",
                                List.of("[COMMITMENT] Rufbereitschaften"))
                ),
                flagged()
        );
    }

    @Test
    void replacesAndDeletesOnlyTheFlaggedSentences() {
        String revised = CoverLetterRefiner.applyReplacementsFromJson(DRAFT, "{}", flagged(), """
                {"replacements":[
                  {"id":1,"text":"ich habe PL/SQL-Prozeduren nach Java migriert."},
                  {"id":2,"text":""}
                ]}
                """);

        assertEquals("""
                Sehr geehrte Damen und Herren,

                ich habe PL/SQL-Prozeduren nach Java migriert.

                Ich habe einen Bachelor in Wirtschaftsinformatik und spreche Deutsch auf C1-Niveau.
                """, revised);
    }

    @Test
    void deletingTheOnlySentenceOfAParagraphLeavesNoExtraBlankLines() {
        String letter = "Guten Tag,\n\nRufbereitschaften übernehme ich gern.\n\nMit freundlichen Grüßen\n";
        List<CoverLetterRefiner.FlaggedSentence> flagged = CoverLetterRefiner.flaggedSentences(letter, ISSUES);

        assertEquals("Guten Tag,\n\nMit freundlichen Grüßen\n",
                CoverLetterRefiner.applyReplacementsFromJson(letter, "{}", flagged,
                        "{\"replacements\":[{\"id\":1,\"text\":\"\"}]}"));
    }

    @Test
    void skipsReplacementsWithNewProblemsUnknownIdsOrTooMuchText() {
        String revised = CoverLetterRefiner.applyReplacementsFromJson(DRAFT, "{}", flagged(), """
                {"replacements":[
                  {"id":1,"text":"ich war federführend an der Migration beteiligt."},
                  {"id":2,"text":"Ich arbeite gern im Team. Ich lerne schnell. Ich bin zuverlässig. Ich bin flexibel."},
                  {"id":7,"text":"Unbekannt."},
                  null
                ]}
                """);

        assertEquals(DRAFT, revised);
    }

    @Test
    void keepsTheLetterWhenTheAnswerIsNotUsable() {
        assertEquals(DRAFT, CoverLetterRefiner.applyReplacementsFromJson(DRAFT, "{}", flagged(), "{}"));

        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean())).thenReturn("not json");
        assertSame(DRAFT, new CoverLetterRefiner(client, 4096, 4096, true, false).revise(DRAFT, "{}", ISSUES));
    }

    @Test
    void sendsOnlyTheFlaggedSentencesWithTheirProblems() {
        LlmChatClient client = mock(LlmChatClient.class);
        org.mockito.ArgumentCaptor<String> message = org.mockito.ArgumentCaptor.forClass(String.class);
        when(client.complete(anyString(), message.capture(), anyDouble(), anyInt(), anyBoolean()))
                .thenReturn("{\"replacements\":[]}");

        new CoverLetterRefiner(client, 4096, 4096, true, false).revise(DRAFT, "{}", ISSUES);

        assertTrue(message.getValue().contains(
                "[1] ich war maßgeblich an der Migration von PL/SQL-Prozeduren beteiligt.\n"
                        + "    problems: [ROLE] maßgeblich"));
        assertTrue(message.getValue().contains("[2] Rufbereitschaften übernehme ich gern."));
        assertTrue(message.getValue().contains("    sentence before: Sehr geehrte Damen und Herren,"));
        assertTrue(message.getValue().contains("    sentence after: Rufbereitschaften übernehme ich gern."));
        assertTrue(!message.getValue().contains("[3]"));
    }

    @Test
    void retriesTwiceWithinTheTotalWaitBudget() {
        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean()))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit", 29.0))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit", 5.0))
                .thenReturn("{\"unsupported\":[]}");
        List<Long> sleeps = new ArrayList<>();

        CoverLetterRefiner.FactCheck check =
                refinerWithRecordedSleeps(client, sleeps).findUnsupportedStatements(LETTER, "{}");

        assertTrue(check.completed());
        assertEquals(List.of(29500L, 5500L), sleeps);
    }

    @Test
    void stopsWhenTheWaitBudgetWouldBeExceeded() {
        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(anyString(), anyString(), anyDouble(), anyInt(), anyBoolean()))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit", 40.0))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit", 30.0));
        List<Long> sleeps = new ArrayList<>();

        assertTrue(!refinerWithRecordedSleeps(client, sleeps).findUnsupportedStatements(LETTER, "{}").completed());
        assertEquals(List.of(40500L), sleeps);
    }

    @Test
    void usesTheRefineModelWhenConfigured() {
        LlmChatClient client = mock(LlmChatClient.class);
        when(client.complete(org.mockito.ArgumentMatchers.eq("small-model"), anyString(), anyString(),
                anyDouble(), anyInt(), anyBoolean())).thenReturn("{\"unsupported\":[]}");

        CoverLetterRefiner refiner = new CoverLetterRefiner(client, 3072, 4096, true, true, " small-model ");

        assertTrue(refiner.findUnsupportedStatements(LETTER, "{}").completed());
        verify(client).complete(org.mockito.ArgumentMatchers.eq("small-model"), anyString(), anyString(),
                anyDouble(), anyInt(), anyBoolean());
    }
}
