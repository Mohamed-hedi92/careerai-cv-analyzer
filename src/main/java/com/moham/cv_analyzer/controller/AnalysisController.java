package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.model.AnalysisResult;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.service.CvProfileNotConfirmedException;
import com.moham.cv_analyzer.service.InvalidPdfException;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import com.moham.cv_analyzer.service.PdfExtractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

import java.security.Principal;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private static final Logger log = LoggerFactory.getLogger(AnalysisController.class);

    static final String INCOMPLETE_ANSWER = "Die KI-Antwort war unvollständig. Versuche es noch einmal.";

    private final PdfExtractionService pdfService;
    private final LlmAnalysisService llmService;
    private final CvProfileService cvProfileService;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public AnalysisController(
            PdfExtractionService pdfService,
            LlmAnalysisService llmService,
            CvProfileService cvProfileService
    ) {
        this.pdfService = pdfService;
        this.llmService = llmService;
        this.cvProfileService = cvProfileService;
    }

    /**
     * Compares a CV with a job ad. The CV is either a confirmed, saved profile
     * ({@code profileId}) or an uploaded PDF ({@code cv}); the profile wins if
     * both are sent, so the user never has to upload the same CV twice.
     */
    @PostMapping
    public ResponseEntity<?> analyze(@RequestParam(value = "cv", required = false) MultipartFile cvFile,
                                     @RequestParam(value = "profileId", required = false) Long profileId,
                                     @RequestParam("jobAd") String jobAd,
                                     Principal principal) {
        if (jobAd == null || jobAd.isBlank()) return badRequest("Bitte füge die Stellenanzeige ein.");
        if (profileId == null) {
            if (cvFile == null || cvFile.isEmpty()) return badRequest("Bitte lade deinen Lebenslauf hoch.");
            if (!"application/pdf".equals(cvFile.getContentType())) return badRequest("Bitte lade eine PDF-Datei hoch.");
        }

        try {
            String cvText;
            if (profileId != null) {
                CvProfileDraft profile = cvProfileService.getConfirmedProfile(profileId, principal.getName());
                cvText = jsonMapper.writeValueAsString(profile);
            } else {
                cvText = pdfService.extractText(cvFile.getInputStream());
                if (cvText.isBlank()) {
                    return ResponseEntity.unprocessableEntity().body(
                            Map.of("error", "Im PDF ist kein lesbarer Text. Falls es ein Scan ist, exportiere den Lebenslauf als Text-PDF."));
                }
            }
            // Personal data the app already knows goes to the AI as placeholders.
            AnalysisResult result = llmService.analyze(principal.getName(), cvText, jobAd,
                    cvProfileService.pseudonymizerFor(principal.getName()));
            return ResponseEntity.ok(result);
        } catch (InvalidPdfException e) {
            return badRequest(e.getMessage());
        } catch (CvProfileNotConfirmedException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", "Das CV-Profil wurde nicht gefunden."));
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