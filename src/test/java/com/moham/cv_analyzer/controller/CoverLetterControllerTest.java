
package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import java.util.NoSuchElementException;
import com.moham.cv_analyzer.requirements.JobRequirement;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.service.CoverLetterPdfService;
import com.moham.cv_analyzer.service.CoverLetterService;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.service.CvProfileNotConfirmedException;
import com.moham.cv_analyzer.service.LlmAnalysisService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CoverLetterController.class)
@Import(CoverLetterControllerTest.AuthenticationPrincipalTestConfig.class)
class CoverLetterControllerTest {

    private static final String EMAIL = "test@example.com";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CoverLetterService coverLetterService;

    @MockitoBean
    private CvProfileService cvProfileService;

    @MockitoBean
    private CoverLetterPdfService pdfService;

    @TestConfiguration
    static class AuthenticationPrincipalTestConfig {

        @Bean
        WebMvcConfigurer authenticationPrincipalConfigurer() {
            return new WebMvcConfigurer() {
                @Override
                public void addArgumentResolvers(
                        List<HandlerMethodArgumentResolver> resolvers) {
                    resolvers.add(
                            new AuthenticationPrincipalArgumentResolver()
                    );
                }
            };
        }
    }

    @BeforeEach
    void setUpAuthentication() {
        UserDetails userDetails = User.withUsername(EMAIL)
                .password("test-password")
                .roles("USER")
                .build();

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                );

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    private String validRequest() {
        return """
                {
                    "cvProfileId": 1,
                    "jobAdvertisement": "Java Backend Developer",
                    "language": "de"
                }
                """;
    }

    @Test
    void pdfUsesContactDetailsFromTheOwnConfirmedProfile() throws Exception {
        CvProfileDraft.PersonalInfo info =
                new CvProfileDraft.PersonalInfo("Max Muster", "max@example.com", "+49 151 0000000", "Bonn");
        CvProfileDraft profile = new CvProfileDraft(info, null, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), CvProfileDraft.ReviewStatus.CONFIRMED);
        when(cvProfileService.getConfirmedProfile(1L, EMAIL)).thenReturn(profile);
        when(pdfService.render(eq(info), eq("Bewerbung als Java-Entwickler"), eq("Bonn"),
                any(), eq("de"), eq("Sehr geehrte Damen und Herren,")))
                .thenReturn("%PDF-1.7".getBytes());

        mockMvc.perform(post("/api/cover-letters/pdf")
                        .contentType("application/json")
                        .content("""
                                {"cvProfileId":1,"letter":"Sehr geehrte Damen und Herren,",
                                 "subject":"Bewerbung als Java-Entwickler","place":"Bonn","language":"de"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("Anschreiben.pdf")))
                .andExpect(content().bytes("%PDF-1.7".getBytes()));
    }

    @Test
    void pdfReturns404ForAForeignProfileAnd400ForAnEmptyLetter() throws Exception {
        when(cvProfileService.getConfirmedProfile(2L, EMAIL)).thenThrow(new NoSuchElementException("x"));

        mockMvc.perform(post("/api/cover-letters/pdf")
                        .contentType("application/json")
                        .content("{\"cvProfileId\":2,\"letter\":\"Text\",\"language\":\"de\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());

        mockMvc.perform(post("/api/cover-letters/pdf")
                        .contentType("application/json")
                        .content("{\"cvProfileId\":1,\"letter\":\"  \",\"language\":\"de\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(pdfService);
    }

    @Test
    void generateShouldReturn200() throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de",
                null
        )).thenReturn(new CoverLetterService.CoverLetterResult(
                "Sehr geehrte Damen und Herren,\n\nich bewerbe mich.",
                List.of("„ISTQB“ steht weder in deinem Profil noch in der Anzeige."),
                List.of("maßgeblich")
        ));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverLetter")
                        .value("Sehr geehrte Damen und Herren,\n\nich bewerbe mich."))
                .andExpect(jsonPath("$.warnings[0]")
                        .value("„ISTQB“ steht weder in deinem Profil noch in der Anzeige."))
                .andExpect(jsonPath("$.corrections[0]").value("maßgeblich"));

        verify(coverLetterService).generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de",
                null
        );
    }

    @Test
    void generateShouldReturn409WhenProfileIsNotConfirmed()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de",
                null
        )).thenThrow(new CvProfileNotConfirmedException(
                "Please confirm your CV profile first."
        ));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Please confirm your CV profile first."));
    }

    @Test
    void generateShouldReturn400ForInvalidInput()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "fr",
                null
        )).thenThrow(new IllegalArgumentException(
                "Die Sprache muss 'de' oder 'en' sein."
        ));

        String invalidLanguageRequest = """
                {
                    "cvProfileId": 1,
                    "jobAdvertisement": "Java Backend Developer",
                    "language": "fr"
                }
                """;

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(invalidLanguageRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Die Sprache muss 'de' oder 'en' sein."));
    }

    @Test
    void generateShouldReturn429WhenAiLimitIsReached()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de",
                null
        )).thenThrow(new LlmAnalysisService.RateLimitException(
                "AI service limit reached."
        ));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("AI service limit reached."));
    }

    @Test
    void answersInEnglishWhenTheRequestAsksForIt() throws Exception {
        mockMvc.perform(post("/api/cover-letters/generate")
                        .header("Accept-Language", "en")
                        .contentType("application/json")
                        .content("""
                                {
                                    "cvProfileId": 1,
                                    "jobAdvertisement": "Java Backend Developer",
                                    "language": "fr"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("The language must be 'de' or 'en'."));
    }

    @Test
    void generateShouldReturn503WhenAiServiceIsUnreachable()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de",
                null
        )).thenThrow(new LlmUnavailableException(
                "Der KI-Dienst ist gerade nicht erreichbar. Versuche es später noch einmal.",
                new RuntimeException("timeout")
        ));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void generateShouldPassRequirementsToService() throws Exception {

        when(coverLetterService.generate(
                eq(1L),
                eq(EMAIL),
                eq("Java Backend Developer"),
                eq("de"),
                any()
        )).thenReturn(new CoverLetterService.CoverLetterResult("Text", List.of(), List.of()));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content("""
                                {
                                    "cvProfileId": 1,
                                    "jobAdvertisement": "Java Backend Developer",
                                    "language": "de",
                                    "requirements": [
                                        {
                                            "requirement": "Deutsch mindestens C1",
                                            "priority": "MUST",
                                            "category": "LANGUAGE",
                                            "evidence": "mindestens C1-Level"
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isOk());

        verify(coverLetterService).generate(
                eq(1L),
                eq(EMAIL),
                eq("Java Backend Developer"),
                eq("de"),
                eq(List.of(new JobRequirement(
                        "Deutsch mindestens C1",
                        JobRequirement.Priority.MUST,
                        JobRequirement.Category.LANGUAGE,
                        "mindestens C1-Level"
                )))
        );
    }

    @Test
    void generateShouldReturn404ForAMissingOrForeignProfile() throws Exception {
        when(coverLetterService.generate(1L, EMAIL, "Java Backend Developer", "de", null))
                .thenThrow(new NoSuchElementException("CV profile not found: 1"));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Dieses Profil gibt es nicht mehr. Lade die Liste neu."));
    }

    @Test
    void generateShouldReturn502ForAnUnusableAiAnswer() throws Exception {
        when(coverLetterService.generate(1L, EMAIL, "Java Backend Developer", "de", null))
                .thenThrow(new LlmResponseException("Der KI-Dienst hat eine leere Antwort geliefert."));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("Die KI-Antwort war unvollständig. Versuche es noch einmal."));
    }

    @Test
    void generateShouldReturn400WithoutProfileId() throws Exception {
        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content("{\"jobAdvertisement\":\"Java\",\"language\":\"de\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bitte wähle ein CV-Profil."));

        verifyNoInteractions(coverLetterService);
    }
}
