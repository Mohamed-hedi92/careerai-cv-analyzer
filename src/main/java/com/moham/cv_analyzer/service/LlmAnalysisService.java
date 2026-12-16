package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.AnalysisResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LlmAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(LlmAnalysisService.class);

    private static final int MAX_CACHE_SIZE = 200;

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
              "suggestions": [ { "title": "string", "detail": "concrete, actionable suggestion" } ],
              "disclaimer": "one sentence: the score is an estimate, not a hiring probability"
            }
            """;

    private final RestClient restClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final String model;
    private final int maxCompletionTokens;

    private final Map<String, AnalysisResult> cache = new ConcurrentHashMap<>();

    public LlmAnalysisService(@Value("${llm.api-key}") String apiKey,
                              @Value("${llm.base-url}") String baseUrl,
                              @Value("${llm.model}") String model,
                              @Value("${llm.max-completion-tokens.analysis:4096}") int maxCompletionTokens) {
        this.model = model;
        this.maxCompletionTokens = maxCompletionTokens;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .build();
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

    // Abbild der API-Antwortstruktur (OpenAI-Format, gilt auch für Groq)
    private record ChatResponse(List<Choice> choices) {
        record Choice(Message message) {}
        record Message(String content) {}
    }

    public AnalysisResult analyze(String cvText, String jobAd) {
        String truncatedCv = truncate(cvText, 15000);
        String truncatedJobAd = truncate(jobAd, 8000);
        String cacheKey = buildCacheKey(normalizeForCache(truncatedCv),
                normalizeForCache(truncatedJobAd));

        AnalysisResult cached = cache.get(cacheKey);
        if (cached != null) {
            log.info("Cache hit – returning stored result");
            return cached;
        }

        LlmAnalysis llm = callLlm(truncatedCv, truncatedJobAd);
        int score = computeScore(llm); // ← NEU: Java rechnet, das LLM „fühlt" nicht mehr

        AnalysisResult result = new AnalysisResult(score,
                llm.matchingSkills().stream().map(m ->
                        new AnalysisResult.MatchingSkill(m.skill(), m.evidence())).toList(),
                llm.gaps().stream().map(g ->
                        new AnalysisResult.Gap(g.requirement(), g.reason(), g.status())).toList(),
                llm.suggestions().stream().map(s ->
                        new AnalysisResult.Suggestion(s.title(), s.detail())).toList(),
                llm.disclaimer());

        if (cache.size() >= MAX_CACHE_SIZE) {
            log.info("Cache full ({} entries) – clearing cache", MAX_CACHE_SIZE);
            cache.clear();
        }
        cache.put(cacheKey, result);
        return result;
    }

    /**
     * Deterministische Score-Berechnung aus den LLM-Listen.
     * matched Skills = 1 Punkt, UNCLEAR-Gaps = 0,5 Punkte, NOT_DOCUMENTED = 0 Punkte.
     */
    private int computeScore(LlmAnalysis llm) { // ← NEU
        List<LlmAnalysis.MatchingSkill> matched =
                llm.matchingSkills() == null ? List.of() : llm.matchingSkills();
        List<LlmAnalysis.Gap> gaps =
                llm.gaps() == null ? List.of() : llm.gaps();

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

        Map<String, Object> request = Map.of(
                "model", model,
                "temperature", 0.0,
                "max_completion_tokens", maxCompletionTokens,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", SYSTEM_PROMPT),
                        Map.of("role", "user", "content", userMessage)));

        log.info("Sending analysis request to LLM (model: {})", model);

        ChatResponse response;
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(ChatResponse.class);
        } catch (HttpClientErrorException.TooManyRequests e) {
            log.warn("Rate limit hit at the LLM provider");
            throw new RateLimitException(
                    "The AI service is receiving too many requests. Please wait a moment and try again.");
        }

        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new IllegalStateException("Empty response from AI provider.");
        }
        String content = response.choices().get(0).message().content();
        log.debug("LLM raw response: {}", content);

        try {
            return jsonMapper.readValue(stripCodeFences(content), LlmAnalysis.class);
        } catch (Exception e) {
            log.error("Could not parse LLM response", e);
            throw e;
        }
    }

    /** Entfernt Copy-Paste-Rauschen (Whitespace, Groß-/Kleinschreibung) für den Cache-Key. */
    private String normalizeForCache(String text) { // ← NEU
        return text.toLowerCase().replaceAll("\\s+", " ").trim();
    }

    /** SHA-256-Hash der normalisierten Eingaben als kompakter Cache-Key. */
    private String buildCacheKey(String cvText, String jobAd) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((cvText + "\u0000" + jobAd).getBytes(StandardCharsets.UTF_8));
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