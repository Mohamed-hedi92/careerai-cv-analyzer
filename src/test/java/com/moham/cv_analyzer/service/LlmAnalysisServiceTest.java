package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.llm.LlmChatClient;
import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.model.AnalysisResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmAnalysisServiceTest {

    private LlmChatClient client;
    private LlmAnalysisService service;

    @BeforeEach
    void setUp() {
        client = mock(LlmChatClient.class);
        service = new LlmAnalysisService(client, 4096);
    }

    private void answer(String json) {
        when(client.complete(anyString(), anyString(), eq(0.0), eq(4096), eq(true))).thenReturn(json);
    }

    @Test
    void handlesMissingListsBlankEntriesAndMissingDisclaimer() {
        answer("""
                {"matchingSkills":[{"skill":" Java ","evidence":"ISO"},null,{"skill":" "}],
                 "gaps":[{"requirement":"Kafka","reason":"nicht erwähnt","status":"unclear"},{"reason":"ohne Anforderung"}]}
                """);

        AnalysisResult result = service.analyze("alice@example.com", "CV mit Java", "Java und Kafka");

        assertEquals(List.of(new AnalysisResult.MatchingSkill("Java", "ISO")), result.matchingSkills());
        assertEquals(List.of(new AnalysisResult.Gap("Kafka", "nicht erwähnt", AnalysisResult.GapStatus.UNCLEAR)),
                result.gaps());
        assertEquals(List.of(), result.suggestions());
        assertEquals(LlmAnalysisService.DEFAULT_DISCLAIMER, result.disclaimer());
        assertEquals(75, result.matchScore());
    }

    @Test
    void scoresMatchesUnclearAndUndocumentedGaps() {
        assertEquals(50, LlmAnalysisService.computeScore(
                List.of(new AnalysisResult.MatchingSkill("Java", "x")),
                List.of(new AnalysisResult.Gap("Kafka", "r", AnalysisResult.GapStatus.NOT_DOCUMENTED))));
        assertEquals(0, LlmAnalysisService.computeScore(List.of(), List.of()));
    }

    @Test
    void reportsAnUnreadableAnswer() {
        answer("kein JSON");

        assertThrows(LlmResponseException.class, () -> service.analyze("alice@example.com", "CV", "Anzeige"));
    }

    @Test
    void reportsAnAnswerWithoutRequirements() {
        answer("{\"suggestions\":[{\"title\":\"Tipp\",\"detail\":\"x\"}]}");

        assertThrows(LlmResponseException.class, () -> service.analyze("alice@example.com", "CV", "Anzeige"));
    }

    @Test
    void sendsCvAndAdAsJsonRequestAndCachesTheResult() {
        answer("{\"matchingSkills\":[{\"skill\":\"Java\",\"evidence\":\"x\"}],\"gaps\":[]}");

        AnalysisResult first = service.analyze("alice@example.com", "Mein CV", "Die Anzeige");
        AnalysisResult second = service.analyze("alice@example.com", "  mein   cv ", "die anzeige");

        assertSame(first, second);
        verify(client, times(1)).complete(anyString(), contains("Mein CV"), eq(0.0), eq(4096), eq(true));
    }

    @Test
    void cacheIsPerUser() {
        answer("{\"matchingSkills\":[{\"skill\":\"Java\",\"evidence\":\"x\"}],\"gaps\":[]}");

        service.analyze("alice@example.com", "Mein CV", "Die Anzeige");
        service.analyze("bob@example.com", "Mein CV", "Die Anzeige");

        verify(client, times(2)).complete(anyString(), anyString(), eq(0.0), eq(4096), eq(true));
    }

    @Test
    void cachedResultExpiresAfterTheTtl() {
        MutableClock clock = new MutableClock();
        LlmAnalysisService timed = new LlmAnalysisService(client, 4096, clock);
        answer("{\"matchingSkills\":[{\"skill\":\"Java\",\"evidence\":\"x\"}],\"gaps\":[]}");

        timed.analyze("alice@example.com", "Mein CV", "Die Anzeige");
        clock.advance(LlmAnalysisService.CACHE_TTL.minusSeconds(1));
        timed.analyze("alice@example.com", "Mein CV", "Die Anzeige");
        verify(client, times(1)).complete(anyString(), anyString(), eq(0.0), eq(4096), eq(true));

        clock.advance(java.time.Duration.ofSeconds(2));
        timed.analyze("alice@example.com", "Mein CV", "Die Anzeige");
        verify(client, times(2)).complete(anyString(), anyString(), eq(0.0), eq(4096), eq(true));
    }

    /** A clock the test moves forward by hand. */
    private static final class MutableClock extends java.time.Clock {
        private java.time.Instant now = java.time.Instant.parse("2026-12-18T10:00:00Z");

        void advance(java.time.Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return java.time.ZoneOffset.UTC;
        }

        @Override
        public java.time.Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public java.time.Instant instant() {
            return now;
        }
    }
}
