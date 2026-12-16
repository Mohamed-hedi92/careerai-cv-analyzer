package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.llm.LlmChatClient;
import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.model.CvProfileDraft;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CvProfileExtractionServiceTest {

    private LlmChatClient client;
    private CvProfileExtractionService service;

    @BeforeEach
    void setUp() {
        client = mock(LlmChatClient.class);
        service = new CvProfileExtractionService(client, 8192);
    }

    @Test
    void cleansMissingAndEmptyPartsAndAlwaysReturnsPending() {
        when(client.complete(anyString(), anyString(), eq(0.0), eq(8192), eq(true))).thenReturn("""
                ```json
                {"professionalSummary":"  ",
                 "skills":[null," Java ",""],
                 "experiences":[null,{"company":"ISO","position":"Entwickler","responsibilities":null,
                                      "technologies":["Spring Boot",null]}],
                 "trainings":[{"title":"Kurs","topics":null}],
                 "education":null,
                 "languages":[null,{"name":"Deutsch","proficiency":"C1"}],
                 "reviewStatus":"CONFIRMED"}
                ```
                """);

        CvProfileDraft draft = service.extractProfile("Lebenslauf");

        assertEquals(new CvProfileDraft.PersonalInfo(null, null, null, null), draft.personalInfo());
        assertNull(draft.professionalSummary());
        assertEquals(List.of("Java"), draft.skills());
        assertEquals(List.of(new CvProfileDraft.Experience("ISO", "Entwickler", null, null,
                List.of(), List.of("Spring Boot"))), draft.experiences());
        assertEquals(List.of(), draft.trainings().get(0).topics());
        assertEquals(List.of(), draft.education());
        assertEquals(List.of(), draft.certifications());
        assertEquals(List.of(new CvProfileDraft.Language("Deutsch", "C1")), draft.languages());
        assertEquals(CvProfileDraft.ReviewStatus.PENDING, draft.reviewStatus());
    }

    @Test
    void reportsAnUnreadableAnswer() {
        when(client.complete(anyString(), anyString(), eq(0.0), eq(8192), eq(true))).thenReturn("Entschuldigung …");

        assertThrows(LlmResponseException.class, () -> service.extractProfile("Lebenslauf"));
    }

    @Test
    void rejectsAnEmptyCvWithoutCallingTheAi() {
        assertThrows(IllegalArgumentException.class, () -> service.extractProfile("  "));
        verifyNoInteractions(client);
    }

    @Test
    void sendsAtMostTheMaximumCvLength() {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        when(client.complete(anyString(), message.capture(), eq(0.0), eq(8192), eq(true))).thenReturn("{}");

        service.extractProfile("x".repeat(CvProfileExtractionService.MAX_CV_LENGTH + 500));

        assertTrue(message.getValue().contains("x".repeat(CvProfileExtractionService.MAX_CV_LENGTH)));
        assertTrue(!message.getValue().contains("x".repeat(CvProfileExtractionService.MAX_CV_LENGTH + 1)));
    }
}
