package com.moham.cv_analyzer.llm;

import com.moham.cv_analyzer.service.LlmAnalysisService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One place for calls to the OpenAI-compatible chat completions API (Groq).
 *
 * <ul>
 *   <li>Connect and read timeouts, so a hanging provider cannot block a
 *       request thread forever.</li>
 *   <li>Error translation: 429 → {@link LlmAnalysisService.RateLimitException},
 *       network errors, timeouts and 5xx → {@link LlmUnavailableException},
 *       other 4xx → {@link IllegalStateException}, empty or unreadable
 *       answers → {@link LlmResponseException}.</li>
 * </ul>
 *
 * <p>Used by every AI feature: analysis, CV extraction, requirement
 * extractor and cover letter.
 */
@Component
public class LlmChatClient {

    private static final Logger log = LoggerFactory.getLogger(LlmChatClient.class);

    private record ChatResponse(List<Choice> choices) {
        private record Choice(Message message) {}
        private record Message(String content) {}
    }

    private final RestClient restClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final String model;

    public LlmChatClient(
            @Value("${llm.api-key}") String apiKey,
            @Value("${llm.base-url}") String baseUrl,
            @Value("${llm.model}") String model,
            @Value("${llm.connect-timeout-seconds:10}") long connectTimeoutSeconds,
            @Value("${llm.read-timeout-seconds:90}") long readTimeoutSeconds
    ) {
        this.model = model;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .build();
    }

    /**
     * Sends one system and one user message and returns the trimmed answer.
     *
     * @param jsonResponse ask the provider for a JSON object answer
     */
    public String complete(
            String systemPrompt,
            String userMessage,
            double temperature,
            int maxCompletionTokens,
            boolean jsonResponse
    ) {
        return complete(null, systemPrompt, userMessage, temperature, maxCompletionTokens, jsonResponse);
    }

    /**
     * Like {@link #complete(String, String, double, int, boolean)}, with
     * another model. Providers such as Groq count rate limits per model, so
     * a second model has its own tokens-per-minute budget.
     *
     * @param modelOverride model to use; null or blank means the configured one
     */
    public String complete(
            String modelOverride,
            String systemPrompt,
            String userMessage,
            double temperature,
            int maxCompletionTokens,
            boolean jsonResponse
    ) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("model", modelOverride == null || modelOverride.isBlank() ? model : modelOverride.trim());
        request.put("temperature", temperature);
        request.put("max_completion_tokens", maxCompletionTokens);
        if (jsonResponse) {
            request.put("response_format", Map.of("type", "json_object"));
        }
        request.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userMessage)
        ));

        byte[] responseBytes;

        try {
            responseBytes = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(byte[].class);

        } catch (HttpClientErrorException.TooManyRequests e) {
            Double retryAfter = parseRetryAfter(
                    e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst("retry-after"));
            log.info("AI provider limit reached; retry-after {} s.", retryAfter);
            throw new LlmAnalysisService.RateLimitException(
                    "Das Limit des KI-Dienstes ist erreicht. Versuche es später noch einmal.", retryAfter);

        } catch (HttpServerErrorException | ResourceAccessException e) {
            log.warn("AI provider not reachable or failing: {}", e.getMessage());
            throw new LlmUnavailableException(
                    "Der KI-Dienst ist gerade nicht erreichbar. Versuche es später noch einmal.", e);

        } catch (HttpClientErrorException e) {
            // 401 (wrong key), 400 (request too large), ...: a configuration
            // or request problem, not something the user can fix by retrying.
            log.error("AI provider rejected the request with HTTP {}.", e.getStatusCode().value());
            throw new IllegalStateException(
                    "The AI service rejected the request (HTTP " + e.getStatusCode().value() + ").", e);
        }

        return extractContent(responseBytes);
    }

    /** Groq sends seconds, sometimes with decimals ("7.66"). Dates are not used by Groq. */
    static Double parseRetryAfter(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            double seconds = Double.parseDouble(value.trim());
            return seconds >= 0 && Double.isFinite(seconds) ? seconds : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String extractContent(byte[] responseBytes) {
        if (responseBytes == null || responseBytes.length == 0) {
            throw new LlmResponseException("Der KI-Dienst hat eine leere Antwort geliefert.");
        }

        ChatResponse response;
        try {
            response = jsonMapper.readValue(
                    new String(responseBytes, StandardCharsets.UTF_8),
                    ChatResponse.class
            );
        } catch (Exception e) {
            throw new LlmResponseException("Der KI-Dienst hat eine unlesbare Antwort geliefert.", e);
        }

        if (response == null
                || response.choices() == null
                || response.choices().isEmpty()
                || response.choices().get(0) == null
                || response.choices().get(0).message() == null
                || response.choices().get(0).message().content() == null
                || response.choices().get(0).message().content().isBlank()) {
            throw new LlmResponseException("Der KI-Dienst hat eine leere Antwort geliefert.");
        }

        return response.choices().get(0).message().content().trim();
    }
}
