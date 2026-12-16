package com.moham.cv_analyzer.llm;

/**
 * The AI provider answered, but the answer is empty or cannot be used
 * (not JSON, wrong structure). Controllers answer 502 Bad Gateway: the
 * request was fine, the upstream answer was not, and trying again often helps.
 *
 * <p>Extends {@link IllegalStateException} so that existing handlers for
 * that type keep working.
 */
public class LlmResponseException extends IllegalStateException {

    public LlmResponseException(String message) {
        super(message);
    }

    public LlmResponseException(String message, Throwable cause) {
        super(message, cause);
    }
}
