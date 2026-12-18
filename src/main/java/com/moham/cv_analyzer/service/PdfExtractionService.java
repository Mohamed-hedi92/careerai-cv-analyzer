package com.moham.cv_analyzer.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads the text of an uploaded CV.
 *
 * <p>The upload is checked before PDFBox parses it: it must carry a PDF
 * header (the browser's content type is not trusted) and may have at most
 * {@code pdf.max-pages} pages. PDFBox buffers into temporary files instead
 * of the heap, so a large or crafted file cannot fill the memory. The upload
 * size itself is limited by spring.servlet.multipart.max-file-size.
 */
@Service
public class PdfExtractionService {

    /** PDF readers accept the header anywhere in the first 1024 bytes. */
    static final int HEADER_SEARCH_LENGTH = 1024;
    private static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    /** Upper bound for decompressed PDF data kept while parsing. */
    static final long MAX_STREAM_CACHE_BYTES = 64L * 1024 * 1024;

    /** More text than any CV has; the AI services cut earlier anyway. */
    static final int MAX_TEXT_LENGTH = 100_000;

    private final int maxPages;

    public PdfExtractionService(@Value("${pdf.max-pages:10}") int maxPages) {
        this.maxPages = maxPages;
    }

    public String extractText(InputStream inputStream) throws IOException {
        byte[] bytes = inputStream.readAllBytes();
        if (!hasPdfHeader(bytes)) {
            throw new InvalidPdfException("Die Datei ist kein PDF.");
        }

        PDDocument document;
        try {
            // Decompressed streams go to temp files, at most MAX_STREAM_CACHE_BYTES:
            // a small file that inflates to gigabytes fails instead of filling the disk.
            document = Loader.loadPDF(bytes, "", null, null,
                    MemoryUsageSetting.setupTempFileOnly(MAX_STREAM_CACHE_BYTES).streamCache);
        } catch (InvalidPasswordException e) {
            throw new InvalidPdfException("Das PDF ist mit einem Passwort geschützt. Speichere es ohne Passwort und lade es erneut hoch.", e);
        } catch (IOException e) {
            throw new InvalidPdfException("Das PDF konnte nicht gelesen werden. Vielleicht ist es beschädigt.", e);
        }

        try (document) {
            if (document.getNumberOfPages() > maxPages) {
                throw new InvalidPdfException("Das PDF hat mehr als " + maxPages + " Seiten.");
            }
            String text;
            try {
                text = new PDFTextStripper().getText(document);
            } catch (IOException e) {
                throw new InvalidPdfException("Das PDF konnte nicht gelesen werden. Vielleicht ist es beschädigt.", e);
            }
            return text.length() > MAX_TEXT_LENGTH ? text.substring(0, MAX_TEXT_LENGTH) : text;
        }
    }

    static boolean hasPdfHeader(byte[] bytes) {
        int limit = Math.min(bytes.length, HEADER_SEARCH_LENGTH) - PDF_HEADER.length;
        for (int start = 0; start <= limit; start++) {
            boolean match = true;
            for (int i = 0; i < PDF_HEADER.length; i++) {
                if (bytes[start + i] != PDF_HEADER[i]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return true;
            }
        }
        return false;
    }
}
