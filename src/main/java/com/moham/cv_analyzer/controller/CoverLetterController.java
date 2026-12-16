package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.CoverLetterRequest;
import com.moham.cv_analyzer.dto.CoverLetterResponse;
import com.moham.cv_analyzer.service.CoverLetterService;
import com.moham.cv_analyzer.service.CvProfileNotConfirmedException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/cover-letters")
public class CoverLetterController {

    private final CoverLetterService coverLetterService;

    public CoverLetterController(CoverLetterService coverLetterService) {
        this.coverLetterService = coverLetterService;
    }

    @PostMapping("/generate")
    public ResponseEntity<CoverLetterResponse> generate(
            @RequestBody CoverLetterRequest request,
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

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleBadRequest(
            IllegalArgumentException exception
    ) {
        return ResponseEntity.badRequest().body(exception.getMessage());
    }

    @ExceptionHandler(CvProfileNotConfirmedException.class)
    public ResponseEntity<String> handleUnconfirmedProfile(
            CvProfileNotConfirmedException exception
    ) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(exception.getMessage());
    }

    @ExceptionHandler(LlmAnalysisService.RateLimitException.class)
    public ResponseEntity<String> handleRateLimit(
            LlmAnalysisService.RateLimitException exception
    ) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(exception.getMessage());
    }

    @ExceptionHandler(LlmUnavailableException.class)
    public ResponseEntity<String> handleUnavailable(
            LlmUnavailableException exception
    ) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(exception.getMessage());
    }
}
