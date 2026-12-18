package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.CvProfileDraft;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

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
    void closingNeverEndsUpAloneOnTheNextPage() throws Exception {
        // Vary the length so the end of the letter hits the page boundary
        // at every possible line.
        for (int extraWords = 0; extraWords <= 120; extraWords += 6) {
            String filler = "Ich habe Java Spring Boot und PostgreSQL eingesetzt. ".repeat(9);
            String letter = "Sehr geehrte Damen und Herren,\n\n"
                    + (filler + "\n\n").repeat(3)
                    + "Projekt ".repeat(extraWords) + "\n\n"
                    + "Ich freue mich auf ein persönliches Gespräch.\n\n"
                    + "Mit freundlichen Grüßen\nMax Muster";

            try (PDDocument document = Loader.loadPDF(
                    service.render(INFO, "Bewerbung", "Bonn", DATE, "de", letter))) {
                int closingPage = pageContaining(document, "Mit freundlichen Grüßen");
                assertEquals(closingPage, pageContaining(document, "Ich freue mich auf ein persönliches Gespräch."),
                        "extra words: " + extraWords);
                assertEquals(closingPage, pageContaining(document, "Bonn, 18.12.2026"),
                        "extra words: " + extraWords);
            }
        }
    }

    @Test
    void splitsTheLetterIntoParagraphsAndFindsTheClosing() {
        List<CoverLetterPdfService.Paragraph> paragraphs = CoverLetterPdfService.paragraphs(
                "Sehr geehrte Damen und Herren,\n\nErster Absatz.\nZweite Zeile.\n\n\nLetzter Absatz.\n\n"
                        + "Mit freundlichen Grüßen\nMax Muster");

        assertEquals(4, paragraphs.size());
        assertEquals(List.of("Erster Absatz.", "Zweite Zeile."), paragraphs.get(1).lines());
        assertEquals(2, paragraphs.get(2).blankLinesBefore());
        assertEquals(2, CoverLetterPdfService.tailStart(paragraphs));
        assertEquals(0, CoverLetterPdfService.tailStart(
                CoverLetterPdfService.paragraphs("Nur ein Absatz ohne Grußformel.")));
    }

    private static int pageContaining(PDDocument document, String text) throws Exception {
        PDFTextStripper stripper = new PDFTextStripper();
        for (int page = 1; page <= document.getNumberOfPages(); page++) {
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            if (stripper.getText(document).contains(text)) {
                return page;
            }
        }
        return -1;
    }

    @Test
    void specialHyphensAndSpacesFromTheAiAreDrawnNormally() throws Exception {
        String letter = "3+\u00A0Jahre Java\u2011Entwicklung, Wartung \u2212 Kosten, 40\u202F% schneller.";

        try (PDDocument document = Loader.loadPDF(service.render(INFO, "Betreff", "Bonn", DATE, "de", letter))) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("3+ Jahre Java-Entwicklung, Wartung - Kosten, 40 % schneller."), text);
        }
    }

    @Test
    void aPercentSignStaysWithItsNumber() {
        assertEquals(List.of("um", "60 %", "verkürzt"), CoverLetterPdfService.words("um 60 % verkürzt"));
        assertEquals(List.of("kostet", "5 €"), CoverLetterPdfService.words("kostet 5 €"));
        assertEquals(List.of("Rabatt", "%"), CoverLetterPdfService.words("Rabatt %"));
    }

    @Test
    void aVeryLongWordIsBrokenQuicklyAndCompletely() throws Exception {
        String word = "W".repeat(12_000);

        long start = System.nanoTime();
        byte[] pdf = service.render(INFO, "Betreff", "Bonn", DATE, "de", word);
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertTrue(millis < 5_000, "took " + millis + " ms");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document).replaceAll("\\s", "");
            assertEquals(12_000, text.chars().filter(c -> c == 'W').count());
        }
    }

    @Test
    void overlongHeaderFieldsAreCut() {
        String header = CoverLetterPdfService.headerLine(
                new CvProfileDraft.PersonalInfo("N".repeat(100_000), null, null, null), false);

        assertEquals(CoverLetterPdfService.MAX_HEADER_FIELD_LENGTH + 1, header.length());
        assertTrue(header.endsWith("…"));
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
