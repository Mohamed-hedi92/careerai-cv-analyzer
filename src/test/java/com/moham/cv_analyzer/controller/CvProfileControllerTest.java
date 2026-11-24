
package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.service.CvProfileExtractionService;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.service.PdfExtractionService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CvProfileController.class)
class CvProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PdfExtractionService pdfExtractionService;

    @MockitoBean
    private CvProfileExtractionService cvProfileExtractionService;

    @MockitoBean
    private CvProfileService cvProfileService;

    private CvProfileDraft createDraft(
            CvProfileDraft.ReviewStatus status) {

        return new CvProfileDraft(
                new CvProfileDraft.PersonalInfo(
                        "Max Muster",
                        "max@example.com",
                        "+49 123456",
                        "Bonn"
                ),
                "Java Backend Developer",
                List.of("Java", "Spring Boot"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                status
        );
    }

    @Test
    void getProfileShouldReturn200() throws Exception {

        when(cvProfileService.getProfile(1L))
                .thenReturn(createDraft(
                        CvProfileDraft.ReviewStatus.PENDING
                ));

        mockMvc.perform(get("/api/cv-profiles/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.profile.personalInfo.fullName")
                        .value("Max Muster"))
                .andExpect(jsonPath("$.profile.reviewStatus")
                        .value("PENDING"));
    }

    @Test
    void getProfileShouldReturn404WhenProfileDoesNotExist()
            throws Exception {

        when(cvProfileService.getProfile(99L))
                .thenThrow(new NoSuchElementException(
                        "CV profile not found: 99"
                ));

        mockMvc.perform(get("/api/cv-profiles/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error")
                        .value("CV profile not found."));
    }

    @Test
    void confirmProfileShouldReturnConfirmedProfile()
            throws Exception {

        CvProfile confirmedEntity = mock(CvProfile.class);

        when(confirmedEntity.getId()).thenReturn(1L);
        when(confirmedEntity.getCreatedAt())
                .thenReturn(Instant.parse("2026-11-23T12:00:00Z"));

        when(cvProfileService.confirmProfile(1L))
                .thenReturn(confirmedEntity);

        when(cvProfileService.getProfile(1L))
                .thenReturn(createDraft(
                        CvProfileDraft.ReviewStatus.CONFIRMED
                ));

        mockMvc.perform(patch("/api/cv-profiles/1/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.profile.reviewStatus")
                        .value("CONFIRMED"));

        verify(cvProfileService).confirmProfile(1L);
    }
}
