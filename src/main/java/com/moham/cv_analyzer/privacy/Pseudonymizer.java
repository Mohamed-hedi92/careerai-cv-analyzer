package com.moham.cv_analyzer.privacy;

import com.moham.cv_analyzer.model.CvProfileDraft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces personal data with placeholders before text goes to the AI, and
 * puts it back into the answer.
 *
 * <p>Two sources of personal data:
 * <ul>
 *   <li>Known values: name, e-mail, phone and place from a CV profile, plus
 *       employers and schools ({@link #addProfile}).</li>
 *   <li>Patterns found in any text: e-mail addresses, phone numbers, links
 *       and German street addresses or postcodes ({@link #mask}).</li>
 * </ul>
 *
 * <p>Each distinct value gets its own placeholder, for example {@code [NAME]},
 * {@code [EMAIL]}, {@code [EMPLOYER_1]}. The same value always gets the same
 * placeholder within one instance, so the AI can still tell that two
 * mentions are the same employer. {@link #unmask} restores exactly the text
 * that was replaced.
 *
 * <p>This is pseudonymisation, not anonymisation: dates, roles and skills
 * stay, and a CV can still be recognisable from them. A name that no profile
 * knows yet (the very first CV upload) is not found either. One instance
 * belongs to one request; it is not thread-safe.
 */
public final class Pseudonymizer {

    /** Told to the AI with every masked text. */
    public static final String PROMPT_NOTE = """

            PRIVACY PLACEHOLDERS:
            Text in square brackets such as [NAME], [EMAIL], [PHONE], [LOCATION],
            [ADDRESS_1], [LINK_1], [EMPLOYER_1] or [INSTITUTION_1] is a placeholder
            for a real value that is hidden for privacy. Where you need such a value,
            copy its placeholder exactly as written, brackets included. Never invent,
            translate, explain or fill in what a placeholder stands for.
            """;

    private static final Pattern TOKEN = Pattern.compile("\\[\\s*([A-Za-z]+(?:_[A-Za-z]+)*(?:_\\d+)?)\\s*]");

    private static final Pattern EMAIL = Pattern.compile(
            "[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+");
    private static final Pattern LINK = Pattern.compile(
            "(?i)(?:https?://|www\\.)[^\\s<>\"'()\\[\\]]+"
                    + "|(?i)(?:linkedin\\.com|github\\.com|gitlab\\.com|xing\\.com)/[^\\s<>\"'()\\[\\]]+");
    private static final Pattern PHONE = Pattern.compile(
            "(?<![\\p{L}\\p{N}+])(?:\\+\\d{1,3}|0)[\\d ()/.-]{6,}\\d");
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)(?:19|20)\\d{2}(?!\\d)");
    private static final Pattern MONTH_YEAR = Pattern.compile("(?<!\\d)\\d{1,2}[./]\\d{4}(?!\\d)");
    private static final Pattern STREET = Pattern.compile(
            "(?:[\\p{Lu}][\\p{L}-]*[ \\t]+)?"
                    + "(?:[\\p{Lu}][\\p{L}.-]*?(?:straße|strasse|str\\.|weg|allee|platz|gasse|damm)"
                    + "|(?:Straße|Strasse|Str\\.|Weg|Allee|Platz|Gasse|Damm))"
                    + "[ \\t]*\\d{1,4}[ \\t]?[a-zA-Z]?(?![\\p{L}\\p{N}])");
    /**
     * "53111 Bonn" at the start of a line or after a comma, a separator or a
     * street placeholder: not "12000 Kunden" in the middle of a sentence.
     */
    private static final Pattern POSTCODE_CITY = Pattern.compile(
            "(?m)(?:^|(?<=[,|·•;][ \\t]{0,3})|(?<=][ \\t,]{0,3}))"
                    + "\\d{5}[ \\t]+[\\p{Lu}][\\p{L}-]+");

    /** A known value and how to find it. */
    private record Known(String kind, String value, Pattern pattern) {
    }

    private final List<Known> known = new ArrayList<>();
    /** Placeholder -> the exact text it replaced. */
    private final Map<String, String> originals = new LinkedHashMap<>();
    /** Exact text -> placeholder. */
    private final Map<String, String> placeholders = new HashMap<>();
    private final Map<String, Integer> counters = new HashMap<>();

    /** Adds the personal data of a CV profile. Null is ignored. */
    public Pseudonymizer addProfile(CvProfileDraft profile) {
        if (profile == null) {
            return this;
        }
        CvProfileDraft.PersonalInfo info = profile.personalInfo();
        if (info != null) {
            addName(info.fullName());
            addValue("EMAIL", info.email(), true);
            addValue("PHONE", info.phone(), true);
            addValue("LOCATION", info.location(), true);
        }
        if (profile.experiences() != null) {
            profile.experiences().stream()
                    .filter(e -> e != null)
                    .forEach(e -> addValue("EMPLOYER", e.company(), true));
        }
        if (profile.education() != null) {
            profile.education().stream()
                    .filter(e -> e != null)
                    .forEach(e -> addValue("INSTITUTION", e.institution(), true));
        }
        if (profile.trainings() != null) {
            profile.trainings().stream()
                    .filter(t -> t != null)
                    .forEach(t -> addValue("INSTITUTION", t.institution(), true));
        }
        return this;
    }

    /** Adds an e-mail address, e.g. the one of the account. */
    public Pseudonymizer addEmail(String email) {
        addValue("EMAIL", email, true);
        return this;
    }

    /**
     * The full name, in any upper or lower case, and each part of it as
     * written (case-sensitive, so "Max" the name and "max." the
     * abbreviation stay apart).
     */
    public Pseudonymizer addName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return this;
        }
        addValue("NAME", fullName, true);
        for (String part : fullName.trim().split("[\\s,]+")) {
            if (part.length() >= 3 && part.chars().allMatch(c -> Character.isLetter(c) || c == '-' || c == '\'')) {
                addValue("NAME_PART", part, false);
                addValue("NAME_PART", part.toUpperCase(Locale.ROOT), false);
            }
        }
        return this;
    }

    /** Words that stand in the company field but name no one ("Freiberuflich"). */
    private static final List<String> NOT_A_NAME = List.of(
            "freiberuflich", "selbstständig", "selbständig", "freelance", "freelancer",
            "self-employed", "selbstaendig", "n/a", "none", "keine", "privat", "private");

    private void addValue(String kind, String value, boolean ignoreCase) {
        if (value == null) {
            return;
        }
        String trimmed = value.trim();
        if (trimmed.length() < 2 || TOKEN.matcher(trimmed).matches()
                || NOT_A_NAME.contains(trimmed.toLowerCase(Locale.ROOT))) {
            return;
        }
        boolean exists = known.stream()
                .anyMatch(k -> k.kind().equals(kind) && k.value().equals(trimmed));
        if (exists) {
            return;
        }
        // Spaces may differ ("Max  Muster", a line break in a PDF). A part of
        // a name is no name inside a compound: "Messaging-Muster" stays.
        boolean part = "NAME_PART".equals(kind);
        StringBuilder regex = new StringBuilder(part ? "(?<![\\p{L}\\p{N}-])" : "(?<![\\p{L}\\p{N}])");
        String[] words = trimmed.split("\\s+");
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                regex.append("\\s+");
            }
            regex.append(Pattern.quote(words[i]));
        }
        regex.append(part ? "(?![\\p{L}\\p{N}-])" : "(?![\\p{L}\\p{N}])");
        int flags = ignoreCase ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
        known.add(new Known(kind, trimmed, Pattern.compile(regex.toString(), flags)));
    }

    /** The text with personal data replaced by placeholders. */
    public String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = text;
        // Longest values first: "Beispiel GmbH Bonn" before "Bonn".
        List<Known> ordered = new ArrayList<>(known);
        ordered.sort(Comparator.comparingInt((Known k) -> k.value().length()).reversed());
        for (Known value : ordered) {
            result = replace(result, value.pattern(), value.kind(), null);
        }
        result = replace(result, EMAIL, "EMAIL", null);
        result = replace(result, LINK, "LINK", null);
        result = replace(result, PHONE, "PHONE", Pseudonymizer::looksLikePhone);
        result = replace(result, STREET, "ADDRESS", null);
        result = replace(result, POSTCODE_CITY, "ADDRESS", null);
        return result;
    }

    /** The text with every placeholder of this instance replaced by its original. */
    public String unmask(String text) {
        if (text == null || text.isEmpty() || originals.isEmpty()) {
            return text;
        }
        Matcher matcher = TOKEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String placeholder = "[" + matcher.group(1).toUpperCase(Locale.ROOT) + "]";
            String original = originals.get(placeholder);
            matcher.appendReplacement(out, Matcher.quoteReplacement(original != null ? original : matcher.group()));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** How many values were replaced so far (for logs and tests). */
    public int replacedCount() {
        return originals.size();
    }

    private interface Check {
        boolean accept(String match);
    }

    private String replace(String text, Pattern pattern, String kind, Check check) {
        List<int[]> protectedSpans = spansOfPlaceholders(text);
        Matcher matcher = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            String match = trimTrailingPunctuation(kind, matcher.group());
            end = start + match.length();
            if (match.isBlank() || overlaps(protectedSpans, start, end) || (check != null && !check.accept(match))) {
                continue;
            }
            out.append(text, last, start).append(placeholderFor(kind, match));
            last = end;
        }
        out.append(text, last, text.length());
        return out.toString();
    }

    private static String trimTrailingPunctuation(String kind, String match) {
        if (!"LINK".equals(kind) && !"EMAIL".equals(kind)) {
            return match.stripTrailing();
        }
        String result = match;
        while (!result.isEmpty() && ".,;:!?".indexOf(result.charAt(result.length() - 1)) >= 0) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static List<int[]> spansOfPlaceholders(String text) {
        List<int[]> spans = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(text);
        while (matcher.find()) {
            spans.add(new int[] {matcher.start(), matcher.end()});
        }
        return spans;
    }

    private static boolean overlaps(List<int[]> spans, int start, int end) {
        for (int[] span : spans) {
            if (start < span[1] && end > span[0]) {
                return true;
            }
        }
        return false;
    }

    private String placeholderFor(String kind, String surface) {
        String existing = placeholders.get(surface);
        if (existing != null) {
            return existing;
        }
        int number = counters.merge(kind, 1, Integer::sum);
        boolean single = "NAME".equals(kind) || "EMAIL".equals(kind)
                || "PHONE".equals(kind) || "LOCATION".equals(kind);
        String placeholder = single && number == 1 ? "[" + kind + "]" : "[" + kind + "_" + number + "]";
        placeholders.put(surface, placeholder);
        originals.put(placeholder, surface);
        return placeholder;
    }

    /** At least 8 digits and no year or month/year in it ("05/2022 - 11/2025"). */
    private static boolean looksLikePhone(String match) {
        long digits = match.chars().filter(Character::isDigit).count();
        if (digits < 8 || digits > 15) {
            return false;
        }
        String spaced = match.replaceAll("[()/.-]", " ");
        return !MONTH_YEAR.matcher(match).find() && !YEAR.matcher(spaced).find();
    }
}
