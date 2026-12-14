package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.CoverLetterRequest;
import com.moham.cv_analyzer.dto.CoverLetterResponse;
import com.moham.cv_analyzer.service.CoverLetterService;
import com.moham.cv_analyzer.service.CvProfileNotConfirmedException;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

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
        String coverLetter = coverLetterService.generate(
                request.cvProfileId(),
                userDetails.getUsername(),
                request.jobAdvertisement(),
                request.language()
        );

        return ResponseEntity.ok()
                .contentType(new org.springframework.http.MediaType(
                        org.springframework.http.MediaType.APPLICATION_JSON,
                        java.nio.charset.StandardCharsets.UTF_8
                ))
                .body(new CoverLetterResponse(coverLetter));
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
}