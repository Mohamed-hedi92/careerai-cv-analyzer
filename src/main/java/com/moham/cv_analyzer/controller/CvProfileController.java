
package com.moham.cv_analyzer.controller;

import com.moham.cv_analyzer.dto.CvProfileSummary;
import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.llm.LlmUnavailableException;
import com.moham.cv_analyzer.service.CvProfileExtractionService;
import com.moham.cv_analyzer.service.CvProfileService;
import com.moham.cv_analyzer.service.ProfileTooLargeException;
import com.moham.cv_analyzer.service.InvalidPdfException;
import com.moham.cv_analyzer.service.LlmAnalysisService;
import com.moham.cv_analyzer.service.PdfExtractionService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/cv-profiles")
public class CvProfileController {

    private static final Logger log =
            LoggerFactory.getLogger(CvProfileController.class);

    private final PdfExtractionService pdfExtractionService;
    private final CvProfileExtractionService cvProfileExtractionService;
    private final CvProfileService cvProfileService;

    public CvProfileController(
            PdfExtractionService pdfExtractionService,
            CvProfileExtractionService cvProfileExtractionService,
            CvProfileService cvProfileService
    ) {
        this.pdfExtractionService = pdfExtractionService;
        this.cvProfileExtractionService = cvProfileExtractionService;
        this.cvProfileService = cvProfileService;
    }

    @PostMapping(
            value = "/extract",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<?> extractProfile(
            @RequestParam("cv") MultipartFile cv,
            @AuthenticationPrincipal UserDetails userDetails
    ) {

        if (cv == null || cv.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Bitte lade deinen Lebenslauf als PDF hoch."));
        }

        try {
            String cvText = pdfExtractionService.extractText(
                    cv.getInputStream()
            );

            if (cvText == null || cvText.isBlank()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Im PDF ist kein lesbarer Text. Falls es ein Scan ist, exportiere den Lebenslauf als Text-PDF."));
            }

            // Personal data the app already knows goes to the AI as placeholders.
            CvProfileDraft draft = cvProfileExtractionService.extractProfile(
                    cvText, cvProfileService.pseudonymizerFor(userDetails.getUsername()));

            CvProfile savedProfile = cvProfileService.saveProfile(
                    draft,
                    userDetails.getUsername()
            );

            return ResponseEntity.ok(
                    Map.of(
                            "id", savedProfile.getId(),
                            "createdAt", savedProfile.getCreatedAt(),
                            "profile", draft
                    )
            );

        } catch (LlmAnalysisService.RateLimitException e) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of(
                            "error",
                            "Das Limit des KI-Dienstes ist erreicht. Versuche es später noch einmal."
                    ));

        } catch (LlmUnavailableException e) {
            log.warn("CV extraction: AI service unavailable: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", e.getMessage()));

        } catch (LlmResponseException e) {
            log.warn("CV extraction: unusable AI answer: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", "Die KI-Antwort war unvollständig. Versuche es noch einmal."));

        } catch (InvalidPdfException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));

        } catch (IOException | IllegalArgumentException e) {
            log.warn("CV extraction input error: {}", e.getMessage());

            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "error",
                            "Das PDF konnte nicht verarbeitet werden."
                    ));

        } catch (Exception e) {
            log.error("Unexpected error during CV profile extraction.", e);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "error",
                            "CV profile extraction failed."
                    ));
        }
    }

    @GetMapping
    public ResponseEntity<?> listProfiles(
            @AuthenticationPrincipal UserDetails userDetails
    ) {

        try {
            List<CvProfileSummary> profiles =
                    cvProfileService.listProfiles(userDetails.getUsername());

            return ResponseEntity.ok(profiles);

        } catch (Exception e) {
            log.error("Deine Profile konnten nicht geladen werden.", e);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Deine Profile konnten nicht geladen werden."));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteProfile(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails
    ) {

        try {
            cvProfileService.deleteProfile(id, userDetails.getUsername());

            return ResponseEntity.noContent().build();

        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Dieses Profil gibt es nicht mehr. Lade die Liste neu."));

        } catch (Exception e) {
            log.error("Das Profil konnte nicht gelöscht werden.", e);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Das Profil konnte nicht gelöscht werden."));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProfile(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails
    ) {

        try {
            CvProfileDraft profile = cvProfileService.getProfile(
                    id,
                    userDetails.getUsername()
            );

            return ResponseEntity.ok(
                    Map.of(
                            "id", id,
                            "profile", profile
                    )
            );

        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Dieses Profil gibt es nicht mehr. Lade die Liste neu."));

        } catch (Exception e) {
            log.error("Das Profil konnte nicht geladen werden.", e);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Das Profil konnte nicht geladen werden."));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateProfile(
            @PathVariable Long id,
            @RequestBody CvProfileDraft updatedDraft,
            @AuthenticationPrincipal UserDetails userDetails
    ) {

        try {
            CvProfile updatedProfile = cvProfileService.updateProfile(
                    id,
                    updatedDraft,
                    userDetails.getUsername()
            );

            return ResponseEntity.ok(
                    Map.of(
                            "id", updatedProfile.getId(),
                            "createdAt", updatedProfile.getCreatedAt(),
                            "profile", cvProfileService.getProfile(
                                    id,
                                    userDetails.getUsername()
                            )
                    )
            );

        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Dieses Profil gibt es nicht mehr. Lade die Liste neu."));

        } catch (ProfileTooLargeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));

        } catch (Exception e) {
            log.error("Das Profil konnte nicht gespeichert werden.", e);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Das Profil konnte nicht gespeichert werden."));
        }
    }

    @PatchMapping("/{id}/confirm")
    public ResponseEntity<?> confirmProfile(
            @PathVariable Long id,
            @AuthenticationPrincipal UserDetails userDetails
    ) {

        try {
            CvProfile confirmedProfile = cvProfileService.confirmProfile(
                    id,
                    userDetails.getUsername()
            );

            CvProfileDraft profile = cvProfileService.getProfile(
                    id,
                    userDetails.getUsername()
            );

            return ResponseEntity.ok(
                    Map.of(
                            "id", confirmedProfile.getId(),
                            "createdAt", confirmedProfile.getCreatedAt(),
                            "profile", profile
                    )
            );

        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Dieses Profil gibt es nicht mehr. Lade die Liste neu."));

        } catch (Exception e) {
            log.error("Das Profil konnte nicht bestätigt werden.", e);

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Das Profil konnte nicht bestätigt werden."));
        }
    }
}
