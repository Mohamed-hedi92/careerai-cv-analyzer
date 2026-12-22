package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.privacy.Pseudonymizer;

import com.moham.cv_analyzer.llm.LlmChatClient;
import com.moham.cv_analyzer.llm.LlmResponseException;
import com.moham.cv_analyzer.model.AnalysisResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@Service
public class LlmAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(LlmAnalysisService.class);

    private static final int MAX_CACHE_SIZE = 200;

    /**
     * How long a result stays cached. The cache holds CV content, so it is
     * kept per user and only briefly: long enough for a double click or a
     * reload, not as a second store of personal data.
     */
    static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private static final String SYSTEM_PROMPT = """
            You are a CV analysis assistant. Compare the user's CV with the provided job advertisement.
            Extract the key requirements from the job advertisement and evaluate each one against the CV.
            Every requirement must appear exactly once: either as a matching skill (with evidence from
            the CV) or as a gap. Never list a requirement in both categories.
            Use only information from the provided CV and job ad. Never invent skills,
            qualifications, or work experience.
            Suggestions must be honest and grounded in the CV: never advise the user
            to claim skills, tools, or experience they do not have. If a requirement
            is missing, suggest truthful ways to address it (learning, projects,
            certifications, or reframing genuinely related experience).
            When a suggestion asks the user to describe experience in more detail,
            do not name example methods, tools or activities the CV does not mention
            (no "e.g. Scrum, pair programming"), and state that it applies only if it
            is true (in German: "nur wenn es zutrifft").
            For each gap, set "status" to exactly one of: "NOT_DOCUMENTED" (the CV does not
            mention it at all) or "UNCLEAR" (the CV hints at it but does not clearly prove it).
            Never use "CONFIRMED_MISSING", because the CV alone cannot prove that a
            candidate lacks a skill.
            The match score is NOT your task – it is calculated separately from your lists.
            Do NOT include a match score in your response.
            Respond in the same language as the job advertisement.
            Respond ONLY with valid JSON in this exact structure:
            {
              "matchingSkills": [ { "skill": "string", "evidence": "short reference from the CV" } ],
              "gaps": [ { "requirement": "string", "reason": "why it is missing or unclear",
                          "status": "NOT_DOCUMENTED or UNCLEAR" } ],
              "suggestions": [ { "title": "string", "detail": "concrete, actionable suggestion" } ]
            }
            """ + Pseudonymizer.PROMPT_NOTE;

    static final String DEFAULT_DISCLAIMER =
            "Der Wert ist eine Schätzung, keine Einstellungswahrscheinlichkeit.";

    private final LlmChatClient llmChatClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final int maxCompletionTokens;

    private record CacheEntry(AnalysisResult result, long expiresAtMillis) {}

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final Clock clock;

    @Autowired
    public LlmAnalysisService(LlmChatClient llmChatClient,
                              @Value("${llm.max-completion-tokens.analysis:4096}") int maxCompletionTokens) {
        this(llmChatClient, maxCompletionTokens, Clock.systemUTC());
    }

    LlmAnalysisService(LlmChatClient llmChatClient, int maxCompletionTokens, Clock clock) {
        this.llmChatClient = llmChatClient;
        this.maxCompletionTokens = maxCompletionTokens;
        this.clock = clock;
    }

    /**
     * Was das LLM liefert – bewusst OHNE Score.
     * Der Score wird in Java berechnet (deterministisch!).
     */
    private record LlmAnalysis(List<MatchingSkill> matchingSkills, // ← NEU
                               List<Gap> gaps,
                               List<Suggestion> suggestions,
                               String disclaimer) {
        record MatchingSkill(String skill, String evidence) {}
        record Gap(String requirement, String reason, AnalysisResult.GapStatus status) {}
        record Suggestion(String title, String detail) {}
    }

    /**
     * @param userKey the user the result belongs to; results are never
     *                shared between users, even for the same CV and ad
     */
    public AnalysisResult analyze(String userKey, String cvText, String jobAd) {
        return analyze(userKey, cvText, jobAd, null);
    }

    /**
     * @param pseudonymizer personal data the app already knows about the user;
     *                      may be null (then only patterns are hidden). The CV
     *                      goes to the AI with placeholders; the result comes
     *                      back with the real values.
     */
    public AnalysisResult analyze(String userKey, String cvText, String jobAd, Pseudonymizer pseudonymizer) {
        Objects.requireNonNull(userKey, "userKey");
        Pseudonymizer privacy = pseudonymizer != null ? pseudonymizer : new Pseudonymizer();
        String truncatedCv = truncate(cvText, 15000);
        String truncatedJobAd = truncate(jobAd, 8000);
        String cacheKey = buildCacheKey(userKey, normalizeForCache(truncatedCv),
                normalizeForCache(truncatedJobAd));

        long now = clock.millis();
        CacheEntry cached = cache.get(cacheKey);
        if (cached != null) {
            if (cached.expiresAtMillis() > now) {
                log.info("Cache hit – returning stored result");
                return cached.result();
            }
            cache.remove(cacheKey, cached);
        }

        LlmAnalysis llm = callLlm(privacy.mask(truncatedCv), truncatedJobAd);

        // The model sometimes leaves out lists or entries. Missing lists are
        // empty, entries without their main field are dropped.
        List<AnalysisResult.MatchingSkill> matched = clean(llm.matchingSkills(), m ->
                isBlank(m.skill()) ? null : new AnalysisResult.MatchingSkill(
                        privacy.unmask(m.skill().trim()), privacy.unmask(m.evidence())));
        List<AnalysisResult.Gap> gaps = clean(llm.gaps(), g ->
                isBlank(g.requirement()) ? null : new AnalysisResult.Gap(
                        privacy.unmask(g.requirement().trim()), privacy.unmask(g.reason()), g.status()));
        List<AnalysisResult.Suggestion> suggestions = clean(llm.suggestions(), s ->
                isBlank(s.title()) && isBlank(s.detail()) ? null : new AnalysisResult.Suggestion(
                        privacy.unmask(s.title()), privacy.unmask(s.detail())));

        if (matched.isEmpty() && gaps.isEmpty()) {
            // Nothing to score: an answer without any requirement is not an analysis.
            throw new LlmResponseException("Die KI-Antwort enthielt keine Anforderungen.");
        }

        AnalysisResult result = new AnalysisResult(
                computeScore(matched, gaps),
                matched,
                gaps,
                suggestions,
                // Fixed text: the model echoed the schema description in English.
                DEFAULT_DISCLAIMER);

        if (cache.size() >= MAX_CACHE_SIZE) {
            cache.values().removeIf(entry -> entry.expiresAtMillis() <= now);
        }
        if (cache.size() >= MAX_CACHE_SIZE) {
            log.info("Cache full ({} entries) – clearing cache", MAX_CACHE_SIZE);
            cache.clear();
        }
        cache.put(cacheKey, new CacheEntry(result, now + CACHE_TTL.toMillis()));
        return result;
    }

    /**
     * Deterministische Score-Berechnung aus den LLM-Listen.
     * matched Skills = 1 Punkt, UNCLEAR-Gaps = 0,5 Punkte, NOT_DOCUMENTED = 0 Punkte.
     */
    static int computeScore(List<AnalysisResult.MatchingSkill> matched, List<AnalysisResult.Gap> gaps) {
        long unclear = gaps.stream()
                .filter(g -> g.status() == AnalysisResult.GapStatus.UNCLEAR)
                .count();

        int total = matched.size() + gaps.size();
        if (total == 0) {
            return 0;
        }
        double points = matched.size() + 0.5 * unclear;
        int score = (int) Math.round(100.0 * points / total);
        log.info("Score computed in Java: {} matched, {} gaps ({} unclear) -> {}",
                matched.size(), gaps.size(), unclear, score);
        return score;
    }

    private LlmAnalysis callLlm(String truncatedCv, String truncatedJobAd) {
        String userMessage = """
                ## JOB ADVERTISEMENT
                %s

                ## CV
                %s
                """.formatted(truncatedJobAd, truncatedCv);

        String content = llmChatClient.complete(SYSTEM_PROMPT, userMessage, 0.0, maxCompletionTokens, true);

        LlmAnalysis parsed;
        try {
            parsed = jsonMapper.readValue(stripCodeFences(content), LlmAnalysis.class);
        } catch (Exception e) {
            log.warn("Could not parse the analysis answer of the AI.");
            throw new LlmResponseException("Die KI-Antwort konnte nicht gelesen werden.", e);
        }
        if (parsed == null) {
            throw new LlmResponseException("Die KI-Antwort war leer.");
        }
        return parsed;
    }

    /** Maps a possibly missing list; null entries and entries mapped to null are dropped. */
    private static <T, R> List<R> clean(List<T> items, Function<T, R> mapper) {
        if (items == null) {
            return List.of();
        }
        return items.stream().filter(Objects::nonNull).map(mapper).filter(Objects::nonNull).toList();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /** Entfernt Copy-Paste-Rauschen (Whitespace, Groß-/Kleinschreibung) für den Cache-Key. */
    private String normalizeForCache(String text) { // ← NEU
        return text.toLowerCase().replaceAll("\\s+", " ").trim();
    }

    /** SHA-256-Hash der normalisierten Eingaben als kompakter Cache-Key. */
    private String buildCacheKey(String userKey, String cvText, String jobAd) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(
                    (userKey + "\u0000" + cvText + "\u0000" + jobAd).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("Could not build cache key", e);
        }
    }

    private String stripCodeFences(String content) {
        String trimmed = content.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceAll("^```(json)?\\s*", "").replaceAll("\\s*```$", "");
        }
        return trimmed;
    }

    private String truncate(String text, int maxChars) {
        return text.length() <= maxChars ? text : text.substring(0, maxChars);
    }

    public static class RateLimitException extends RuntimeException {

        /** Seconds the provider asked us to wait (HTTP retry-after), or null if unknown. */
        private final Double retryAfterSeconds;

        public RateLimitException(String message) {
            this(message, null);
        }

        public RateLimitException(String message, Double retryAfterSeconds) {
            super(message);
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public Double retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}