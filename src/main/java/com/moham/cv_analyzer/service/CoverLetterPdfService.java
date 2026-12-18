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
import java.util.regex.Pattern;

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
 *
 * <p>The end of the letter is kept together: the last paragraph, the
 * closing formula, the name and the date never get split across pages, so
 * a second page never holds only "Mit freundlichen Grüßen".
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
    private static final float LINE_FACTOR = 1.35f;

    /** The closing formula: it stays on one page with the paragraph before it. */
    private static final Pattern CLOSING = Pattern.compile(
            "^(mit (freundlichen|besten|herzlichen) grüßen|freundliche grüße|beste grüße|viele grüße"
                    + "|kind regards|best regards|yours sincerely|yours faithfully|sincerely)[,.!]?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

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

                String closingPlace = blankToNull(place);
                String dateLine = null;
                if (date != null) {
                    String formatted = (english ? ENGLISH_DATE : GERMAN_DATE).format(date);
                    dateLine = closingPlace == null ? formatted : closingPlace + ", " + formatted;
                }
                float bodyLeading = BODY_SIZE * LINE_FACTOR;

                List<Paragraph> paragraphs = paragraphs(letter);
                int tailStart = tailStart(paragraphs);
                for (int i = 0; i < paragraphs.size(); i++) {
                    Paragraph paragraph = paragraphs.get(i);
                    if (i == tailStart) {
                        float tail = 0;
                        for (int j = i; j < paragraphs.size(); j++) {
                            tail += paragraphs.get(j).blankLinesBefore() * bodyLeading
                                    + writer.height(paragraphs.get(j).lines(), regular, BODY_SIZE);
                        }
                        if (dateLine != null) {
                            tail += 2 * bodyLeading + writer.height(List.of(dateLine), regular, BODY_SIZE);
                        }
                        writer.keepTogether(tail);
                    }
                    writer.space(paragraph.blankLinesBefore() * bodyLeading);
                    for (String line : paragraph.lines()) {
                        writer.paragraph(line, regular, BODY_SIZE, 0f);
                    }
                }

                if (dateLine != null) {
                    writer.space(2 * bodyLeading);
                    writer.paragraph(dateLine, regular, BODY_SIZE, 0f);
                }
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not render cover letter PDF", e);
        }
    }

    /** Lines that belong together, and how many blank lines came before them. */
    record Paragraph(int blankLinesBefore, List<String> lines) {
    }

    static List<Paragraph> paragraphs(String letter) {
        List<Paragraph> paragraphs = new ArrayList<>();
        List<String> current = null;
        int blank = 0;
        for (String raw : letter.strip().replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            String line = raw.strip();
            if (line.isEmpty()) {
                blank++;
                current = null;
                continue;
            }
            if (current == null) {
                current = new ArrayList<>();
                paragraphs.add(new Paragraph(blank, current));
                blank = 0;
            }
            current.add(line);
        }
        return paragraphs;
    }

    /**
     * Index of the first paragraph that must stay on the same page as the
     * end of the letter: the one before the closing formula, or the last
     * paragraph if there is no closing formula.
     */
    static int tailStart(List<Paragraph> paragraphs) {
        for (int i = paragraphs.size() - 1; i >= 0; i--) {
            if (CLOSING.matcher(paragraphs.get(i).lines().get(0)).matches()) {
                return Math.max(0, i - 1);
            }
        }
        return Math.max(0, paragraphs.size() - 1);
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

    /** Longest value of one header field; the profile JSON itself has no field limits. */
    static final int MAX_HEADER_FIELD_LENGTH = 200;

    private static void addIfPresent(List<String> parts, String value, String label) {
        String trimmed = blankToNull(value);
        if (trimmed != null) {
            if (trimmed.length() > MAX_HEADER_FIELD_LENGTH) {
                trimmed = trimmed.substring(0, MAX_HEADER_FIELD_LENGTH) + "…";
            }
            parts.add(label + trimmed);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /**
     * Characters the AI likes to write that Helvetica cannot draw, mapped to
     * ones it can: special hyphens and spaces. (A number and its "%" or "€"
     * stay on one line; see {@link #words}.)
     */
    static String normalize(String text) {
        String normalized = text
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '\u2013')
                .replace('\u2212', '-')
                .replace("\u200B", "")
                .replace("\u00AD", "")
                .replaceAll("[\u00A0\u2007\u2009\u200A\u202F]", " ");
        return normalized;
    }

    /**
     * The words of a line, split at spaces. A "%" or "€" after a number stays
     * with the number ("60 %" is one word), so the unit never starts a line.
     */
    static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        for (String word : text.split(" +")) {
            if (word.isEmpty()) {
                continue;
            }
            int last = words.size() - 1;
            if (last >= 0 && (word.charAt(0) == '%' || word.charAt(0) == '€')
                    && Character.isDigit(words.get(last).charAt(words.get(last).length() - 1))) {
                words.set(last, words.get(last) + " " + word);
            } else {
                words.add(word);
            }
        }
        return words;
    }

    /** Replaces every character the font cannot draw with "?". */
    static String drawable(String text, PDFont font) {
        text = normalize(text);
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
        private boolean atPageTop;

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
            atPageTop = true;
        }

        /** Vertical space; none at the top of a new page. */
        void space(float points) {
            if (!atPageTop) {
                y -= points;
            }
        }

        /** Starts a new page unless the next {@code height} points fit on this one. */
        void keepTogether(float height) throws IOException {
            float pageHeight = PDRectangle.A4.getHeight() - MARGIN_TOP - MARGIN_BOTTOM;
            if (!atPageTop && height <= pageHeight && y - height < MARGIN_BOTTOM) {
                newPage();
            }
        }

        float height(List<String> lines, PDFont font, float size) throws IOException {
            float total = 0;
            for (String line : lines) {
                total += wrap(drawable(line, font), font, size).size() * size * LINE_FACTOR;
            }
            return total;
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
                atPageTop = false;
            }
        }

        void rule() throws IOException {
            atPageTop = false;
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
            for (String word : words(text)) {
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
                // One pass over its characters, summing their widths, so a
                // 12,000-character word costs linear time, not cubic.
                List<String> pieces = breakLongWord(word, font, size);
                lines.addAll(pieces.subList(0, pieces.size() - 1));
                current.append(pieces.get(pieces.size() - 1));
            }
            if (!current.isEmpty()) {
                lines.add(current.toString());
            }
            return lines;
        }

        /**
         * Splits a word into pieces that each fit the line width. The last
         * piece may be shorter and continues the line.
         */
        private List<String> breakLongWord(String word, PDFont font, float size) throws IOException {
            List<String> pieces = new ArrayList<>();
            int start = 0;
            float lineWidth = 0;
            int i = 0;
            while (i < word.length()) {
                int codePoint = word.codePointAt(i);
                int next = i + Character.charCount(codePoint);
                float charWidth = textWidth(word.substring(i, next), font, size);
                if (lineWidth + charWidth > width && i > start) {
                    pieces.add(word.substring(start, i));
                    start = i;
                    lineWidth = 0;
                }
                lineWidth += charWidth;
                i = next;
            }
            pieces.add(word.substring(start));
            return pieces;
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
