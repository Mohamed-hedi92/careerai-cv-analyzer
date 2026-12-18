package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.CoverLetterPdfRequest;
import com.moham.cv_analyzer.dto.CoverLetterRequest;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.service.CoverLetterPdfService;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.dto.CoverLetterResponse;
import com.moham.cv_analyzer.service.CoverLetterService;
import com.moham.cv_analyzer.service.CvProfileNotConfirmedException;
import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/cover-letters")
public class CoverLetterController {

    private static final ZoneId LETTER_ZONE = ZoneId.of("Europe/Berlin");

    private final CoverLetterService coverLetterService;
    private final CvProfileService cvProfileService;
    private final CoverLetterPdfService pdfService;

    public CoverLetterController(CoverLetterService coverLetterService,
                                 CvProfileService cvProfileService,
                                 CoverLetterPdfService pdfService) {
        this.coverLetterService = coverLetterService;
        this.cvProfileService = cvProfileService;
        this.pdfService = pdfService;
    }

    @PostMapping("/generate")
    public ResponseEntity<CoverLetterResponse> generate(
            @Valid @RequestBody CoverLetterRequest request,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        CoverLetterService.CoverLetterResult result = coverLetterService.generate(
                request.cvProfileId(),
                userDetails.getUsername(),
                request.jobAdvertisement(),
                request.language(),
                request.requirements()
        );

        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8))
                .body(new CoverLetterResponse(result.coverLetter(), result.warnings(), result.corrections()));
    }

    /**
     * The letter from the editor as an A4 PDF. Name and contact details in
     * the header come from the user's own confirmed profile, never from the
     * request. No AI call, so no rate limit.
     */
    @PostMapping("/pdf")
    public ResponseEntity<byte[]> pdf(
            @Valid @RequestBody CoverLetterPdfRequest request,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        CvProfileDraft profile = cvProfileService.getConfirmedProfile(
                request.cvProfileId(), userDetails.getUsername());

        byte[] pdf = pdfService.render(
                profile.personalInfo(),
                request.subject(),
                request.place(),
                LocalDate.now(LETTER_ZONE),
                request.language(),
                request.letter());

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("Anschreiben.pdf").build().toString())
                .body(pdf);
    }

    // All errors as JSON {"error": "..."}, like the other endpoints.

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException exception) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** Missing profile or one of another user: same answer, nothing to learn from it. */
    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(NoSuchElementException exception) {
        return error(HttpStatus.NOT_FOUND, "Dieses Profil gibt es nicht mehr. Lade die Liste neu.");
    }

    @ExceptionHandler(CvProfileNotConfirmedException.class)
    public ResponseEntity<Map<String, String>> handleUnconfirmedProfile(CvProfileNotConfirmedException exception) {
        return error(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(LlmAnalysisService.RateLimitException.class)
    public ResponseEntity<Map<String, String>> handleRateLimit(LlmAnalysisService.RateLimitException exception) {
        return error(HttpStatus.TOO_MANY_REQUESTS, exception.getMessage());
    }

    @ExceptionHandler(LlmUnavailableException.class)
    public ResponseEntity<Map<String, String>> handleUnavailable(LlmUnavailableException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(LlmResponseException.class)
    public ResponseEntity<Map<String, String>> handleUnusableAnswer(LlmResponseException exception) {
        return error(HttpStatus.BAD_GATEWAY, "Die KI-Antwort war unvollständig. Versuche es noch einmal.");
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8))
                .body(Map.of("error", message == null ? status.getReasonPhrase() : message));
    }
}
