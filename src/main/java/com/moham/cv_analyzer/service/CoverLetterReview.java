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
 *   <li>{@link #findUnsupportedClaims(String, String, String)}: hints the
 *       user should check before sending. Nothing is removed; the user
 *       decides.
 *       <ul>
 *         <li>Facts: percentages, counts and product/certificate names that
 *             occur neither in the profile nor in the job advertisement.</li>
 *         <li>Role wording ("maßgeblich", "Konzeption"), activities
 *             ("Workshops", "Code-Reviews") and commitments made on the
 *             candidate's behalf ("Rufbereitschaft", "Umzug") that the
 *             profile does not contain. The job advertisement is no evidence
 *             here: an ad asking for on-call duty does not mean the
 *             candidate agreed to it.</li>
 *         <li>Generic phrases the prompt forbids but the model still uses.</li>
 *       </ul></li>
 * </ul>
 */
public final class CoverLetterReview {

    static final int MAX_WARNINGS = 12;

    /** Words that overstate the candidate's role. Checked against the profile. */
    private static final List<String> ROLE_WORDS = List.of(
            "maßgeblich", "federführend", "konzeption", "leitend", "hauptverantwortlich", "verantwort");

    /** Activities the model likes to add. Checked against the profile. */
    private static final List<String> ACTIVITY_WORDS = List.of(
            "workshop", "code-review", "code review", "mentor", "schulung", "vortr",
            "teamleitung", "teamlead", "projektleitung", "führungsverantwortung");

    /** Promises in the candidate's name. Checked against the profile. */
    private static final List<String> COMMITMENT_WORDS = List.of(
            "rufbereitschaft", "bereitschaftsdienst", "reisebereit", "umzug", "umzuziehen",
            "schichtdienst", "überstunden", "wochenendarbeit", "on-call", "relocat",
            "willing to travel");

    /** Generic phrases the system prompt forbids. Always reported. */
    private static final List<String> GENERIC_PHRASES = List.of(
            "ich bin überzeugt", "bin ich überzeugt", "gewinnbringend", "nahtlos",
            "tiefes verständnis", "hochmotiviert", "wertvollen beitrag", "idealer kandidat",
            "idealen kandidaten", "mit großem interesse", "leidenschaft",
            "fundierte kenntnisse", "fundierten kenntnisse", "fundiertes wissen");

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
     * @param profileJson      the confirmed profile as JSON
     * @param jobAdvertisement the job advertisement
     */
    public static List<String> findUnsupportedClaims(String letter, String profileJson, String jobAdvertisement) {
        if (letter == null || letter.isBlank()) {
            return List.of();
        }

        String profile = normalizeTypography(profileJson == null ? "" : profileJson).toLowerCase(Locale.ROOT);
        String haystack = profile + "\n"
                + normalizeTypography(jobAdvertisement == null ? "" : jobAdvertisement).toLowerCase(Locale.ROOT);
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

        for (Issue issue : findRevisableIssues(letter, profileJson)) {
            warnings.add(issue.warning());
        }

        List<String> result = new ArrayList<>(warnings);
        return result.size() > MAX_WARNINGS ? List.copyOf(result.subList(0, MAX_WARNINGS)) : List.copyOf(result);
    }

    /** Kinds of wording a revision round can fix without new facts. */
    public enum IssueKind {
        ROLE, ACTIVITY, COMMITMENT, PHRASE,
        /** Found by the AI fact check, not by these rules. */
        UNSUPPORTED
    }

    /** A passage of the letter, as written, and why it is a problem. */
    public record Issue(String text, IssueKind kind) {

        public String warning() {
            return switch (kind) {
                case ROLE -> "„" + text + "“: Stimmt deine Rolle so? Dein Profil sagt das nicht.";
                case ACTIVITY -> "„" + text + "“ steht nicht in deinem Profil.";
                case COMMITMENT -> "„" + text + "“ ist eine Zusage in deinem Namen. "
                        + "Behalte sie nur, wenn du sie wirklich geben willst.";
                case PHRASE -> "„" + text + "“ klingt nach Floskel. "
                        + "Besser konkret mit einem Beispiel aus deinem Profil.";
                case UNSUPPORTED -> "„" + text + "“: Dafür gibt es in deinem Profil keinen Beleg.";
            };
        }
    }

    /**
     * Role wording, activities and commitments the profile does not contain,
     * and generic phrases. These can be fixed by rewording or removing them,
     * so they are what the revision round gets to fix.
     */
    public static List<Issue> findRevisableIssues(String letter, String profileJson) {
        if (letter == null || letter.isBlank()) {
            return List.of();
        }
        String profile = normalizeTypography(profileJson == null ? "" : profileJson).toLowerCase(Locale.ROOT);

        List<Issue> issues = new ArrayList<>();
        findWordsNotIn(letter, ROLE_WORDS, profile).forEach(w -> issues.add(new Issue(w, IssueKind.ROLE)));
        findWordsNotIn(letter, ACTIVITY_WORDS, profile).forEach(w -> issues.add(new Issue(w, IssueKind.ACTIVITY)));
        findWordsNotIn(letter, COMMITMENT_WORDS, profile).forEach(w -> issues.add(new Issue(w, IssueKind.COMMITMENT)));
        findWordsNotIn(letter, GENERIC_PHRASES, "").forEach(w -> issues.add(new Issue(w, IssueKind.PHRASE)));
        return List.copyOf(issues);
    }

    /**
     * Finds each stem in the letter and returns the full word as written
     * ("Rufbereitschaften" for "rufbereitschaft"), unless the stem occurs in
     * the given source text.
     */
    private static List<String> findWordsNotIn(String letter, List<String> stems, String source) {
        List<String> found = new ArrayList<>();
        for (String stem : stems) {
            if (source.contains(stem)) {
                continue;
            }
            Matcher matcher = Pattern.compile(
                    "(?<![\\p{L}])" + Pattern.quote(stem) + "[\\p{L}-]*",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
            ).matcher(letter);
            if (matcher.find()) {
                found.add(matcher.group());
            }
        }
        return found;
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
