package com.moham.cv_analyzer.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfExtractionServiceTest {

    private final PdfExtractionService service = new PdfExtractionService(10);

    /** A PDF with the given number of pages; the first page carries the text. */
    private static byte[] pdf(int pages, String text) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (i == 0 && text != null) {
                    try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        content.newLineAtOffset(72, 700);
                        content.showText(text);
                        content.endText();
                    }
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    private String extract(byte[] bytes) throws IOException {
        return service.extractText(new ByteArrayInputStream(bytes));
    }

    @Test
    void readsTheTextOfAValidPdf() throws IOException {
        assertTrue(extract(pdf(1, "Max Muster Java Backend")).contains("Max Muster Java Backend"));
    }

    @Test
    void rejectsAFileThatIsNotAPdfWhateverItsName() {
        InvalidPdfException e = assertThrows(InvalidPdfException.class,
                () -> extract("PK\u0003\u0004 a zip renamed to cv.pdf".getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals("Die Datei ist kein PDF.", e.getMessage());
    }

    @Test
    void rejectsAPdfWithTooManyPages() throws IOException {
        byte[] tooLong = pdf(11, "x");

        InvalidPdfException e = assertThrows(InvalidPdfException.class, () -> extract(tooLong));
        assertEquals("The PDF has more than 10 pages.", e.getMessage());
    }

    @Test
    void acceptsExactlyTheMaximumNumberOfPages() throws IOException {
        assertTrue(extract(pdf(10, "zehn Seiten")).contains("zehn Seiten"));
    }

    @Test
    void rejectsADamagedPdf() {
        assertThrows(InvalidPdfException.class,
                () -> extract("%PDF-1.7\nnothing that PDFBox can parse".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void findsTheHeaderOnlyWithinTheFirst1024Bytes() {
        byte[] early = ("   %PDF-1.4").getBytes(StandardCharsets.US_ASCII);
        assertTrue(PdfExtractionService.hasPdfHeader(early));

        byte[] late = (" ".repeat(PdfExtractionService.HEADER_SEARCH_LENGTH) + "%PDF-1.4")
                .getBytes(StandardCharsets.US_ASCII);
        assertFalse(PdfExtractionService.hasPdfHeader(late));
        assertFalse(PdfExtractionService.hasPdfHeader(new byte[0]));
    }
}
