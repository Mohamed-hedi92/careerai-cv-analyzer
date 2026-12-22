package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.model.AnalysisResult;
import com.moham.cv_analyzer.service.InvalidPdfException;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import com.moham.cv_analyzer.service.PdfExtractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.security.Principal;
import java.util.Map;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AnalysisController.class);

    static final String INCOMPLETE_ANSWER = "Die KI-Antwort war unvollständig. Versuche es noch einmal.";

    private final PdfExtractionService pdfService;
    private final LlmAnalysisService llmService;
    private final CvProfileService cvProfileService;

    public AnalysisController(
            PdfExtractionService pdfService,
            LlmAnalysisService llmService,
            CvProfileService cvProfileService
    ) {
        this.pdfService = pdfService;
        this.llmService = llmService;
        this.cvProfileService = cvProfileService;
    }

    @PostMapping
    public ResponseEntity<?> analyze(@RequestParam("cv") MultipartFile cvFile,
                                     @RequestParam("jobAd") String jobAd,
                                     Principal principal) {
        if (cvFile.isEmpty()) return badRequest("Bitte lade deinen Lebenslauf hoch.");
        if (!"application/pdf".equals(cvFile.getContentType())) return badRequest("Bitte lade eine PDF-Datei hoch.");
        if (jobAd == null || jobAd.isBlank()) return badRequest("Bitte füge die Stellenanzeige ein.");

        try {
            String cvText = pdfService.extractText(cvFile.getInputStream());
            if (cvText.isBlank()) {
                return ResponseEntity.unprocessableEntity().body(
                        Map.of("error", "Im PDF ist kein lesbarer Text. Falls es ein Scan ist, exportiere den Lebenslauf als Text-PDF."));
            }
            // Personal data the app already knows goes to the AI as placeholders.
            AnalysisResult result = llmService.analyze(principal.getName(), cvText, jobAd,
                    cvProfileService.pseudonymizerFor(principal.getName()));
            return ResponseEntity.ok(result);
        } catch (InvalidPdfException e) {
            return badRequest(e.getMessage());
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
            return ResponseEntity.internalServerError().body(Map.of("error", "Die Analyse hat nicht geklappt. Versuche es noch einmal."));
        }
    }

    private ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}