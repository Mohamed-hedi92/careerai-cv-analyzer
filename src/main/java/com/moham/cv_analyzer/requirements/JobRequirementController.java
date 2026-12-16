package com.moham.cv_analyzer.requirements;

import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/job-requirements")
public class JobRequirementController {

    private static final Logger log = LoggerFactory.getLogger(JobRequirementController.class);

    public record ExtractRequest(String jobAdvertisement) {
    }

    private final JobRequirementExtractionService extractionService;

    public JobRequirementController(JobRequirementExtractionService extractionService) {
        this.extractionService = extractionService;
    }

    @PostMapping("/extract")
    public JobRequirements extract(@RequestBody ExtractRequest request) {
        return extractionService.extract(request == null ? null : request.jobAdvertisement());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(LlmAnalysisService.RateLimitException.class)
    public ResponseEntity<Map<String, String>> handleRateLimit(LlmAnalysisService.RateLimitException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(LlmUnavailableException.class)
    public ResponseEntity<Map<String, String>> handleUnavailable(LlmUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleFailure(IllegalStateException exception) {
        log.error("Requirement extraction failed.", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "The requirements could not be extracted. Please try again."));
    }
}
