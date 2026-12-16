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

        AnalysisResult result = service.analyze("CV mit Java", "Java und Kafka");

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

        assertThrows(LlmResponseException.class, () -> service.analyze("CV", "Anzeige"));
    }

    @Test
    void reportsAnAnswerWithoutRequirements() {
        answer("{\"suggestions\":[{\"title\":\"Tipp\",\"detail\":\"x\"}]}");

        assertThrows(LlmResponseException.class, () -> service.analyze("CV", "Anzeige"));
    }

    @Test
    void sendsCvAndAdAsJsonRequestAndCachesTheResult() {
        answer("{\"matchingSkills\":[{\"skill\":\"Java\",\"evidence\":\"x\"}],\"gaps\":[]}");

        AnalysisResult first = service.analyze("Mein CV", "Die Anzeige");
        AnalysisResult second = service.analyze("  mein   cv ", "die anzeige");

        assertSame(first, second);
        verify(client, times(1)).complete(anyString(), contains("Mein CV"), eq(0.0), eq(4096), eq(true));
    }
}
