package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.model.AnalysisResult;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.privacy.Pseudonymizer;
import com.moham.cv_analyzer.service.CvProfileNotConfirmedException;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import com.moham.cv_analyzer.service.PdfExtractionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.security.Principal;
import java.util.List;
import java.util.NoSuchElementException;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AnalysisController.class)
class AnalysisControllerTest {

    private static final String EMAIL = "test@example.com";
    private static final Principal USER = new UsernamePasswordAuthenticationToken(EMAIL, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
    private static final AnalysisResult RESULT = new AnalysisResult(80, List.of(), List.of(), List.of(), "Hinweis");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PdfExtractionService pdfService;

    @MockitoBean
    private LlmAnalysisService llmService;

    @MockitoBean
    private CvProfileService cvProfileService;

    @BeforeEach
    void signIn() {
        SecurityContextHolder.getContext().setAuthentication((UsernamePasswordAuthenticationToken) USER);
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static CvProfileDraft confirmedProfile() {
        return new CvProfileDraft(
                new CvProfileDraft.PersonalInfo("Max Muster", "max@example.com", "+49 123456", "Bonn"),
                "Java Backend Developer",
                List.of("Java", "Spring Boot"),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                CvProfileDraft.ReviewStatus.CONFIRMED
        );
    }

    @Test
    void analysesSavedProfileWithoutPdf() throws Exception {
        when(cvProfileService.getConfirmedProfile(7L, EMAIL)).thenReturn(confirmedProfile());
        when(cvProfileService.pseudonymizerFor(EMAIL)).thenReturn(new Pseudonymizer());
        when(llmService.analyze(eq(EMAIL), anyString(), eq("Java gesucht"), any()))
                .thenReturn(RESULT);

        mockMvc.perform(multipart("/api/analysis")
                        .param("profileId", "7")
                        .param("jobAd", "Java gesucht")
                        .principal(USER))
                .andExpect(status().isOk());

        // The profile text goes to the AI; no PDF is read.
        verify(llmService).analyze(eq(EMAIL), contains("Spring Boot"), eq("Java gesucht"), any());
        verifyNoInteractions(pdfService);
    }

    @Test
    void unconfirmedProfileIsRejected() throws Exception {
        when(cvProfileService.getConfirmedProfile(7L, EMAIL))
                .thenThrow(new CvProfileNotConfirmedException("Bitte bestätige zuerst dein CV-Profil."));

        mockMvc.perform(multipart("/api/analysis")
                        .param("profileId", "7")
                        .param("jobAd", "Java gesucht")
                        .principal(USER))
                .andExpect(status().isConflict());

        verifyNoInteractions(llmService);
    }

    @Test
    void unknownProfileIsNotFound() throws Exception {
        when(cvProfileService.getConfirmedProfile(99L, EMAIL))
                .thenThrow(new NoSuchElementException("CV profile not found: 99"));

        mockMvc.perform(multipart("/api/analysis")
                        .param("profileId", "99")
                        .param("jobAd", "Java gesucht")
                        .principal(USER))
                .andExpect(status().isNotFound());
    }

    @Test
    void neitherProfileNorPdfIsBadRequest() throws Exception {
        mockMvc.perform(multipart("/api/analysis")
                        .param("jobAd", "Java gesucht")
                        .principal(USER))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(llmService);
    }

    @Test
    void pdfUploadStillWorks() throws Exception {
        when(pdfService.extractText(any())).thenReturn("Max Muster, Java");
        when(cvProfileService.pseudonymizerFor(EMAIL)).thenReturn(new Pseudonymizer());
        when(llmService.analyze(eq(EMAIL), eq("Max Muster, Java"), eq("Java gesucht"), any()))
                .thenReturn(RESULT);

        mockMvc.perform(multipart("/api/analysis")
                        .file(new MockMultipartFile("cv", "cv.pdf", "application/pdf", new byte[]{1, 2, 3}))
                        .param("jobAd", "Java gesucht")
                        .principal(USER))
                .andExpect(status().isOk());
    }
}
