
package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.service.CoverLetterService;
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
    void generateShouldReturn200() throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de"
        )).thenReturn("Sehr geehrte Damen und Herren,\n\nich bewerbe mich.");

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverLetter")
                        .value("Sehr geehrte Damen und Herren,\n\nich bewerbe mich."));

        verify(coverLetterService).generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de"
        );
    }

    @Test
    void generateShouldReturn409WhenProfileIsNotConfirmed()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de"
        )).thenThrow(new CvProfileNotConfirmedException(
                "Please confirm your CV profile first."
        ));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isConflict())
                .andExpect(content().string(
                        "Please confirm your CV profile first."
                ));
    }

    @Test
    void generateShouldReturn400ForInvalidInput()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "fr"
        )).thenThrow(new IllegalArgumentException(
                "Language must be either 'de' or 'en'."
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
                .andExpect(content().string(
                        "Language must be either 'de' or 'en'."
                ));
    }

    @Test
    void generateShouldReturn429WhenAiLimitIsReached()
            throws Exception {

        when(coverLetterService.generate(
                1L,
                EMAIL,
                "Java Backend Developer",
                "de"
        )).thenThrow(new LlmAnalysisService.RateLimitException(
                "AI service limit reached."
        ));

        mockMvc.perform(post("/api/cover-letters/generate")
                        .contentType("application/json")
                        .content(validRequest()))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().string(
                        "AI service limit reached."
                ));
    }
}
