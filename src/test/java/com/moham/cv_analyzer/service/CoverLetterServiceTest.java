package com.moham.cv_analyzer.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CoverLetterServiceTest {

    @Mock
    private CvProfileService cvProfileService;

    private CoverLetterService coverLetterService;

    @BeforeEach
    void setUp() {
        coverLetterService = new CoverLetterService(
                cvProfileService,
                "test-api-key",
                "https://example.com/v1",
                "test-model",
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
                        "de"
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
                        "de"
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
                        "de"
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
                        "fr"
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
                        "de"
                )
        );

        verify(cvProfileService).getConfirmedProfile(
                1L,
                "user@example.com"
        );
    }
}