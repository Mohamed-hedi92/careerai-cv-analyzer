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
                .thenThrow(new IllegalStateException("The AI provider returned an empty response."));
        CoverLetterRefiner refiner = refinerWithRecordedSleeps(client, new ArrayList<>());

        assertTrue(!refiner.findUnsupportedStatements(LETTER, "{}").completed());
        assertSame(LETTER, refiner.revise(LETTER, "{}", List.of(
                new CoverLetterReview.Issue("maßgeblich", CoverLetterReview.IssueKind.ROLE))));
    }
}
