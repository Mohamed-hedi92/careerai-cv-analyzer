package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.CvProfileDraft;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sets a cover letter as an A4 PDF, in the common German short form:
 *
 * <pre>
 * Name | Ort | Telefon … | E-Mail: …        (one line, small, ruled off)
 *
 * Betreff                                    (bold)
 *
 * Sehr geehrte …                             (the letter text as given)
 * …
 * Mit freundlichen Grüßen
 * Name
 *
 * Ort, TT.MM.JJJJ
 * </pre>
 *
 * <p>The standard Helvetica font covers German and Western European text
 * (WinAnsi). A character outside it (an emoji, say) is replaced by "?"
 * instead of failing the whole export.
 */
@Service
public class CoverLetterPdfService {

    private static final float MM = 72f / 25.4f;
    private static final float MARGIN_LEFT = 25 * MM;
    private static final float MARGIN_RIGHT = 20 * MM;
    private static final float MARGIN_TOP = 20 * MM;
    private static final float MARGIN_BOTTOM = 20 * MM;

    private static final float HEADER_SIZE = 9f;
    private static final float SUBJECT_SIZE = 12f;
    private static final float BODY_SIZE = 11f;
    private static final float LINE_FACTOR = 1.45f;

    private static final DateTimeFormatter GERMAN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter ENGLISH_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    public byte[] render(CvProfileDraft.PersonalInfo personalInfo, String subject, String place,
                         LocalDate date, String language, String letter) {
        boolean english = "en".equals(language);

        try (PDDocument document = new PDDocument()) {
            PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

            String name = personalInfo == null ? null : blankToNull(personalInfo.fullName());
            document.getDocumentInformation().setTitle(blankToNull(subject));
            document.getDocumentInformation().setAuthor(name);

            try (Writer writer = new Writer(document)) {
                String header = headerLine(personalInfo, english);
                if (header != null) {
                    writer.paragraph(header, regular, HEADER_SIZE, 0.35f);
                    writer.rule();
                    writer.space(BODY_SIZE * LINE_FACTOR * 2);
                }

                if (blankToNull(subject) != null) {
                    writer.paragraph(subject.strip(), bold, SUBJECT_SIZE, 0f);
                    writer.space(BODY_SIZE * LINE_FACTOR * 1.5f);
                }

                for (String line : letter.strip().replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
                    if (line.isBlank()) {
                        writer.space(BODY_SIZE * LINE_FACTOR);
                    } else {
                        writer.paragraph(line.strip(), regular, BODY_SIZE, 0f);
                    }
                }

                String closingPlace = blankToNull(place);
                if (date != null) {
                    String formatted = (english ? ENGLISH_DATE : GERMAN_DATE).format(date);
                    writer.space(BODY_SIZE * LINE_FACTOR * 2);
                    writer.paragraph(closingPlace == null ? formatted : closingPlace + ", " + formatted,
                            regular, BODY_SIZE, 0f);
                }
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not render cover letter PDF", e);
        }
    }

    static String headerLine(CvProfileDraft.PersonalInfo info, boolean english) {
        if (info == null) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        addIfPresent(parts, info.fullName(), "");
        addIfPresent(parts, info.location(), "");
        addIfPresent(parts, info.phone(), english ? "Phone " : "Telefon ");
        addIfPresent(parts, info.email(), english ? "Email: " : "E-Mail: ");
        return parts.isEmpty() ? null : String.join(" | ", parts);
    }

    private static void addIfPresent(List<String> parts, String value, String label) {
        String trimmed = blankToNull(value);
        if (trimmed != null) {
            parts.add(label + trimmed);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Replaces every character the font cannot draw with "?". */
    static String drawable(String text, PDFont font) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(codePoint -> {
            String character = new String(Character.toChars(codePoint));
            if (codePoint == '\t') {
                out.append("    ");
                return;
            }
            try {
                font.encode(character);
                out.append(character);
            } catch (IllegalArgumentException | IOException e) {
                out.append('?');
            }
        });
        return out.toString();
    }

    /** Writes lines top to bottom and starts a new page when one is full. */
    private static final class Writer implements AutoCloseable {
        private final PDDocument document;
        private final float width;
        private PDPageContentStream stream;
        private float y;

        Writer(PDDocument document) throws IOException {
            this.document = document;
            this.width = PDRectangle.A4.getWidth() - MARGIN_LEFT - MARGIN_RIGHT;
            newPage();
        }

        private void newPage() throws IOException {
            if (stream != null) {
                stream.close();
            }
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = PDRectangle.A4.getHeight() - MARGIN_TOP;
        }

        void space(float points) {
            y -= points;
        }

        /** One source line, wrapped at word boundaries to the text width. */
        void paragraph(String text, PDFont font, float size, float grey) throws IOException {
            float leading = size * LINE_FACTOR;
            for (String line : wrap(drawable(text, font), font, size)) {
                if (y - leading < MARGIN_BOTTOM) {
                    newPage();
                }
                y -= leading;
                stream.beginText();
                stream.setNonStrokingColor(grey, grey, grey);
                stream.setFont(font, size);
                stream.newLineAtOffset(MARGIN_LEFT, y);
                stream.showText(line);
                stream.endText();
            }
        }

        void rule() throws IOException {
            y -= 4;
            stream.setStrokingColor(0.75f, 0.75f, 0.75f);
            stream.setLineWidth(0.5f);
            stream.moveTo(MARGIN_LEFT, y);
            stream.lineTo(MARGIN_LEFT + width, y);
            stream.stroke();
        }

        private List<String> wrap(String text, PDFont font, float size) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (String word : text.split(" +")) {
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (textWidth(candidate, font, size) <= width) {
                    current.setLength(0);
                    current.append(candidate);
                    continue;
                }
                if (!current.isEmpty()) {
                    lines.add(current.toString());
                    current.setLength(0);
                }
                // A single word longer than the line (a long URL): break it.
                while (textWidth(word, font, size) > width) {
                    int cut = word.length() - 1;
                    while (cut > 1 && textWidth(word.substring(0, cut), font, size) > width) {
                        cut--;
                    }
                    lines.add(word.substring(0, cut));
                    word = word.substring(cut);
                }
                current.append(word);
            }
            if (!current.isEmpty()) {
                lines.add(current.toString());
            }
            return lines;
        }

        private static float textWidth(String text, PDFont font, float size) throws IOException {
            return font.getStringWidth(text) / 1000f * size;
        }

        @Override
        public void close() throws IOException {
            stream.close();
        }
    }
}
