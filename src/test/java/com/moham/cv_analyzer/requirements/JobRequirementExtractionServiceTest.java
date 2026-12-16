package com.moham.cv_analyzer.requirements;

import com.moham.cv_analyzer.llm.LlmChatClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobRequirementExtractionServiceTest {

    private static final String JOB_AD = """
            Wir suchen Java-Entwickler (w/m/d) bei INFOLOG.
            Du bringst sehr gute Kenntnisse in Java und SQL-Datenbanken mit.
            Deutsch mindestens C1-Level. Interesse an Testing ist von Vorteil.
            """;

    @Mock
    private LlmChatClient llmChatClient;

    private JobRequirementExtractionService service;

    @BeforeEach
    void setUp() {
        service = new JobRequirementExtractionService(llmChatClient, 4096);
    }

    @Test
    void returnsGroundedRequirementsAndCountsDiscardedOnes() {
        ArgumentCaptor<String> userMessage = ArgumentCaptor.forClass(String.class);
        when(llmChatClient.complete(anyString(), userMessage.capture(), eq(0.0), eq(4096), eq(true)))
                .thenReturn("""
                        {
                          "jobTitle": "Java-Entwickler (w/m/d)",
                          "company": "INFOLOG",
                          "requirements": [
                            {"requirement": "Java", "priority": "MUST", "category": "TECHNOLOGY",
                             "evidence": "sehr gute Kenntnisse in Java"},
                            {"requirement": "Deutsch C1", "priority": "MUST", "category": "LANGUAGE",
                             "evidence": "Deutsch mindestens C1-Level"},
                            {"requirement": "Testing", "priority": "nice to have", "category": "unknown",
                             "evidence": "Interesse an Testing ist von Vorteil"},
                            {"requirement": "Kubernetes", "priority": "MUST", "category": "TECHNOLOGY",
                             "evidence": "Erfahrung mit Kubernetes"}
                          ]
                        }
                        """);

        JobRequirements result = service.extract(JOB_AD);

        assertEquals("Java-Entwickler (w/m/d)", result.jobTitle());
        assertEquals("INFOLOG", result.company());
        assertEquals(3, result.requirements().size());
        assertEquals(1, result.discardedWithoutEvidence());
        assertEquals(JobRequirement.Priority.NICE_TO_HAVE, result.requirements().get(2).priority());
        assertEquals(JobRequirement.Category.OTHER, result.requirements().get(2).category());

        // The ad is sent inside a randomly named data tag.
        assertTrue(userMessage.getValue().matches("(?s)^<job_ad_[0-9a-f]{8}>\n.*\n</job_ad_[0-9a-f]{8}>$"));
    }

    @Test
    void acceptsAnswerInCodeFencesAndNullFields() {
        when(llmChatClient.complete(anyString(), anyString(), eq(0.0), eq(4096), eq(true)))
                .thenReturn("```json\n{\"jobTitle\": \"null\", \"company\": null, \"requirements\": null}\n```");

        JobRequirements result = service.extract(JOB_AD);

        assertNull(result.jobTitle());
        assertNull(result.company());
        assertTrue(result.requirements().isEmpty());
    }

    @Test
    void rejectsUnreadableAnswer() {
        when(llmChatClient.complete(anyString(), anyString(), eq(0.0), eq(4096), eq(true)))
                .thenReturn("Here are the requirements: Java, SQL");

        assertThrows(IllegalStateException.class, () -> service.extract(JOB_AD));
    }

    @Test
    void rejectsEmptyOrTooLongAdWithoutCallingTheAi() {
        assertThrows(IllegalArgumentException.class, () -> service.extract(" "));
        assertThrows(IllegalArgumentException.class,
                () -> service.extract("x".repeat(JobRequirementExtractionService.MAX_JOB_AD_LENGTH + 1)));

        verifyNoInteractions(llmChatClient);
    }

    @Test
    void unknownPriorityCountsAsRequired() {
        assertEquals(JobRequirement.Priority.MUST, JobRequirementExtractionService.parsePriority(null));
        assertEquals(JobRequirement.Priority.MUST, JobRequirementExtractionService.parsePriority("required"));
        assertEquals(JobRequirement.Priority.NICE_TO_HAVE,
                JobRequirementExtractionService.parsePriority("NICE_TO_HAVE"));
    }
}
