package com.moham.cv_analyzer.requirements;

import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(JobRequirementController.class)
class JobRequirementControllerTest {

    private static final String BODY = """
            {"jobAdvertisement": "Java-Entwickler, Deutsch mindestens C1-Level"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JobRequirementExtractionService extractionService;

    @Test
    void extractReturnsRequirements() throws Exception {
        when(extractionService.extract("Java-Entwickler, Deutsch mindestens C1-Level"))
                .thenReturn(new JobRequirements("Java-Entwickler", null, List.of(new JobRequirement(
                        "Deutsch C1",
                        JobRequirement.Priority.MUST,
                        JobRequirement.Category.LANGUAGE,
                        "Deutsch mindestens C1-Level"
                )), 1));

        mockMvc.perform(post("/api/job-requirements/extract")
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobTitle").value("Java-Entwickler"))
                .andExpect(jsonPath("$.requirements[0].priority").value("MUST"))
                .andExpect(jsonPath("$.requirements[0].category").value("LANGUAGE"))
                .andExpect(jsonPath("$.requirements[0].evidence").value("Deutsch mindestens C1-Level"))
                .andExpect(jsonPath("$.discardedWithoutEvidence").value(1));
    }

    @Test
    void invalidInputReturns400AsJson() throws Exception {
        when(extractionService.extract("Java-Entwickler, Deutsch mindestens C1-Level"))
                .thenThrow(new IllegalArgumentException("Bitte füge die Stellenanzeige ein."));

        mockMvc.perform(post("/api/job-requirements/extract")
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bitte füge die Stellenanzeige ein."));
    }

    @Test
    void aiLimitReturns429AndUnreachableAiReturns503() throws Exception {
        when(extractionService.extract("Java-Entwickler, Deutsch mindestens C1-Level"))
                .thenThrow(new LlmAnalysisService.RateLimitException("limit"))
                .thenThrow(new LlmUnavailableException("down", new RuntimeException()));

        mockMvc.perform(post("/api/job-requirements/extract")
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(post("/api/job-requirements/extract")
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void unreadableAiAnswerReturns500WithoutInternalDetails() throws Exception {
        when(extractionService.extract("Java-Entwickler, Deutsch mindestens C1-Level"))
                .thenThrow(new IllegalStateException("Die KI hat eine unlesbare Anforderungsliste geliefert."));

        mockMvc.perform(post("/api/job-requirements/extract")
                        .contentType("application/json")
                        .content(BODY))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Die Anforderungen konnten nicht erkannt werden. Versuche es noch einmal."));
    }
}
