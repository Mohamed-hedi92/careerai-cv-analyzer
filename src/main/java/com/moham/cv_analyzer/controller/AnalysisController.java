/*package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.model.AnalysisResult;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import com.moham.cv_analyzer.service.PdfExtractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.client.HttpClientErrorException;

import java.util.Map;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AnalysisController.class); // ← NEU

    private final PdfExtractionService pdfService;
    private final LlmAnalysisService llmService;

    public AnalysisController(PdfExtractionService pdfService, LlmAnalysisService llmService) {
        this.pdfService = pdfService;
        this.llmService = llmService;
    }

    @PostMapping("/extract-test")
    public ResponseEntity<?> extractTest(@RequestParam("cv") MultipartFile cvFile) {
        if (cvFile.isEmpty()) {
            return badRequest("Please upload a CV file.");
        }
        if (!"application/pdf".equals(cvFile.getContentType())) {
            return badRequest("Only PDF files are supported.");
        }
        try {
            String text = pdfService.extractText(cvFile.getInputStream());
            if (text.isBlank()) {
                return ResponseEntity.unprocessableEntity().body(
                        Map.of("error", "CV could not be read – possibly a scanned PDF without text."));
            }
            return ResponseEntity.ok(Map.of(
                    "characters", text.length(),
                    "preview", text.substring(0, Math.min(500, text.length()))));
        } catch (Exception e) {
            log.error("PDF extraction failed", e); // ← NEU
            return ResponseEntity.internalServerError().body(Map.of("error", "Could not process the PDF."));
        }
    }


    @PostMapping
    public ResponseEntity<?> analyze(@RequestParam("cv") MultipartFile cvFile,
                                     @RequestParam("jobAd") String jobAd) {

        if (cvFile.isEmpty()) {
            return badRequest("Please upload a CV file.");
        }

        if (!"application/pdf".equals(cvFile.getContentType())) {
            return badRequest("Only PDF files are supported.");
        }

        if (jobAd == null || jobAd.isBlank()) {
            return badRequest("Please paste a job advertisement.");
        }

        try {
            String cvText = pdfService.extractText(cvFile.getInputStream());

            if (cvText.isBlank()) {
                return ResponseEntity.unprocessableEntity().body(
                        Map.of("error",
                                "CV could not be read – possibly a scanned PDF without text."));
            }

            AnalysisResult result = llmService.analyze(cvText, jobAd);

            return ResponseEntity.ok(result);

        } catch (HttpClientErrorException.TooManyRequests e) {

            log.warn("Groq rate limit reached.");

            return ResponseEntity.status(429).body(
                    Map.of("error",
                            "The AI service is temporarily busy. Please wait a few seconds and try again.")
            );

        } catch (Exception e) {

            log.error("Analysis failed", e);

            return ResponseEntity.internalServerError().body(
                    Map.of("error", "Analysis failed. Please try again.")
            );
        }
    }

    private ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}*/
package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.model.AnalysisResult;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import com.moham.cv_analyzer.service.PdfExtractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AnalysisController.class);

    static final String INCOMPLETE_ANSWER = "The AI answer was incomplete. Please try again.";

    private final PdfExtractionService pdfService;
    private final LlmAnalysisService llmService;

    public AnalysisController(PdfExtractionService pdfService, LlmAnalysisService llmService) {
        this.pdfService = pdfService;
        this.llmService = llmService;
    }

    @PostMapping("/extract-test")
    public ResponseEntity<?> extractTest(@RequestParam("cv") MultipartFile cvFile) {
        if (cvFile.isEmpty()) {
            return badRequest("Please upload a CV file.");
        }
        if (!"application/pdf".equals(cvFile.getContentType())) {
            return badRequest("Only PDF files are supported.");
        }
        try {
            String text = pdfService.extractText(cvFile.getInputStream());
            if (text.isBlank()) {
                return ResponseEntity.unprocessableEntity().body(
                        Map.of("error", "CV could not be read – possibly a scanned PDF without text."));
            }
            return ResponseEntity.ok(Map.of(
                    "characters", text.length(),
                    "preview", text.substring(0, Math.min(500, text.length()))));
        } catch (Exception e) {
            log.error("PDF extraction failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Could not process the PDF."));
        }
    }

    @PostMapping
    public ResponseEntity<?> analyze(@RequestParam("cv") MultipartFile cvFile,
                                     @RequestParam("jobAd") String jobAd) {
        if (cvFile.isEmpty()) return badRequest("Please upload a CV file.");
        if (!"application/pdf".equals(cvFile.getContentType())) return badRequest("Only PDF files are supported.");
        if (jobAd == null || jobAd.isBlank()) return badRequest("Please paste a job advertisement.");

        try {
            String cvText = pdfService.extractText(cvFile.getInputStream());
            if (cvText.isBlank()) {
                return ResponseEntity.unprocessableEntity().body(
                        Map.of("error", "CV could not be read – possibly a scanned PDF without text."));
            }
            AnalysisResult result = llmService.analyze(cvText, jobAd);
            return ResponseEntity.ok(result);
        } catch (LlmAnalysisService.RateLimitException e) {
            return ResponseEntity.status(429).body(Map.of("error", e.getMessage()));
        } catch (LlmUnavailableException e) {
            log.warn("Analysis: AI service unavailable: {}", e.getMessage());
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (LlmResponseException e) {
            log.warn("Analysis: unusable AI answer: {}", e.getMessage());
            return ResponseEntity.status(502).body(Map.of("error", INCOMPLETE_ANSWER));
        } catch (Exception e) {
            log.error("Analysis failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Analysis failed. Please try again."));
        }
    }

    private ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}