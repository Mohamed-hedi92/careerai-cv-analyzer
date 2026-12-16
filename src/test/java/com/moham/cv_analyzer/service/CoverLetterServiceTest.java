package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.llm.LlmChatClient;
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
        coverLetterService = new CoverLetterService(
                cvProfileService,
                llmChatClient,
                4096
        );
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
}
