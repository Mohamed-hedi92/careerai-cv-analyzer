package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.CvProfileDraft;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoverLetterPdfServiceTest {

    private static final CvProfileDraft.PersonalInfo INFO = new CvProfileDraft.PersonalInfo(
            "Max Muster", "max@example.com", "+49 151 0000000", "12345 Bonn");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 18);

    private final CoverLetterPdfService service = new CoverLetterPdfService();

    @Test
    void setsHeaderSubjectLetterAndPlaceWithDate() throws Exception {
        byte[] pdf = service.render(INFO, "Bewerbung als Java-Entwickler (w/m/d)", "Bonn", DATE, "de",
                "Sehr geehrte Damen und Herren,\n\nich bewerbe mich um die Stelle. Größe, Maße, „Zitat“ – ok.\n\n"
                        + "Mit freundlichen Grüßen\nMax Muster");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertEquals(1, document.getNumberOfPages());
            assertTrue(text.contains("Max Muster | 12345 Bonn | Telefon +49 151 0000000 | E-Mail: max@example.com"), text);
            assertTrue(text.contains("Bewerbung als Java-Entwickler (w/m/d)"));
            assertTrue(text.contains("Größe, Maße, „Zitat“ – ok."));
            assertTrue(text.contains("Bonn, 18.12.2026"));
            assertTrue(text.indexOf("Mit freundlichen Grüßen") < text.indexOf("Bonn, 18.12.2026"));
            assertEquals("Bewerbung als Java-Entwickler (w/m/d)", document.getDocumentInformation().getTitle());
        }
    }

    @Test
    void longLettersWrapAndContinueOnANewPage() throws Exception {
        String paragraph = "Java Spring Boot PostgreSQL ".repeat(40);
        String letter = (paragraph + "\n\n").repeat(12);

        try (PDDocument document = Loader.loadPDF(service.render(INFO, "Betreff", "Bonn", DATE, "de", letter))) {
            assertTrue(document.getNumberOfPages() >= 2);
        }
    }

    @Test
    void charactersOutsideTheFontDoNotFailTheExport() throws Exception {
        byte[] pdf = service.render(INFO, "Betreff 😀", "Bonn", DATE, "de", "Gruß 😀 und Łódź");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Gruß ? und ?ód?"), text);
        }
    }

    @Test
    void englishUsesEnglishLabelsAndDate() {
        assertEquals("Max Muster | 12345 Bonn | Phone +49 151 0000000 | Email: max@example.com",
                CoverLetterPdfService.headerLine(INFO, true));
    }

    @Test
    void missingContactDetailsAreLeftOut() throws Exception {
        assertEquals("Max Muster", CoverLetterPdfService.headerLine(
                new CvProfileDraft.PersonalInfo("Max Muster", " ", null, ""), false));
        assertNull(CoverLetterPdfService.headerLine(null, false));

        byte[] pdf = service.render(null, null, null, DATE, "en", "Dear Sir or Madam,");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Dear Sir or Madam,"));
            assertTrue(text.contains("18 December 2026"));
        }
    }
}
