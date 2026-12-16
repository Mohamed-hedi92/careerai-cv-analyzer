package com.moham.cv_analyzer.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks applied to a generated cover letter before it reaches the user.
 *
 * <ul>
 *   <li>{@link #normalizeTypography(String)}: replaces characters that look
 *       like normal ones on screen but break in fonts, PDFs, applicant
 *       tracking systems and keyword search (e.g. the non-breaking hyphen
 *       U+2011 the model likes to use).</li>
 *   <li>{@link #findUnsupportedClaims(String, String)}: lists percentages,
 *       counts and product/certificate names in the letter that occur
 *       neither in the confirmed profile nor in the job advertisement. They
 *       are not removed: the user decides. A hit is a strong hint at an
 *       invented fact.</li>
 * </ul>
 */
public final class CoverLetterReview {

    static final int MAX_WARNINGS = 10;

    /** "40 %", "40%", "40 Prozent", "12,5 percent" */
    private static final Pattern PERCENTAGE = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s?(?:%|prozent|percent)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** "über 50", "mehr als 3", "more than 20", "rund 100" */
    private static final Pattern COUNT = Pattern.compile(
            // (?<!\p{L}) instead of \b: \b does not treat "ü" as a letter.
            // A percentage ("rund 40 %") is checked by PERCENTAGE already.
            "(?<![\\p{L}\\d])(?:über|mehr als|rund|circa|ca\\.|more than|over|around|about)\\s+(\\d{1,6})(?!\\d)"
                    + "(?!\\s?(?:%|prozent|percent))",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * Words with at least two capital letters: acronyms and product names
     * such as ISTQB, AWS, SonarQube, GitLab. Ordinary German nouns have only
     * one capital letter and are not matched.
     */
    private static final Pattern NAMED_TERM = Pattern.compile("[\\p{L}\\d][\\p{L}\\d+#]*");

    private CoverLetterReview() {
    }

    public static String normalizeTypography(String text) {
        if (text == null) {
            return null;
        }
        return text
                .replace("­", "")                    // soft hyphen
                .replaceAll("[‐‑‒]", "-")  // hyphen, non-breaking hyphen, figure dash
                .replaceAll("[   ]", " "); // no-break spaces
    }

    /**
     * @param sources everything the letter may legitimately draw on, i.e. the
     *                profile as JSON and the job advertisement
     */
    public static List<String> findUnsupportedClaims(String letter, String sources) {
        if (letter == null || letter.isBlank()) {
            return List.of();
        }

        String haystack = normalizeTypography(sources == null ? "" : sources).toLowerCase(Locale.ROOT);
        String compactHaystack = haystack.replaceAll("\\s+", "");
        Set<String> warnings = new LinkedHashSet<>();

        Matcher percentage = PERCENTAGE.matcher(letter);
        while (percentage.find()) {
            String number = percentage.group(1);
            boolean documented = compactHaystack.contains(number + "%")
                    || haystack.contains(number + " prozent")
                    || haystack.contains(number + " percent");
            if (!documented) {
                warnings.add("„" + percentage.group().trim() + "“ steht nicht in deinem Profil.");
            }
        }

        Matcher count = COUNT.matcher(letter);
        while (count.find()) {
            String number = count.group(1);
            if (!Pattern.compile("(?<!\\d)" + number + "(?!\\d)").matcher(haystack).find()) {
                warnings.add("„" + count.group().trim() + "“: Die Zahl " + number
                        + " steht nicht in deinem Profil.");
            }
        }

        Matcher term = NAMED_TERM.matcher(letter);
        while (term.find()) {
            String word = term.group();
            if (word.length() >= 3
                    && countUppercase(word) >= 2
                    && !haystack.contains(word.toLowerCase(Locale.ROOT))) {
                warnings.add("„" + word + "“ steht weder in deinem Profil noch in der Anzeige.");
            }
        }

        List<String> result = new ArrayList<>(warnings);
        return result.size() > MAX_WARNINGS ? List.copyOf(result.subList(0, MAX_WARNINGS)) : List.copyOf(result);
    }

    private static int countUppercase(String word) {
        int count = 0;
        for (int i = 0; i < word.length(); i++) {
            if (Character.isUpperCase(word.charAt(i))) {
                count++;
            }
        }
        return count;
    }
}
