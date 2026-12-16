package com.moham.cv_analyzer.llm;

/**
 * The AI provider could not be reached or failed on its side (network error,
 * timeout, HTTP 5xx). The request itself may be fine; retrying later can help.
 */
public class LlmUnavailableException extends RuntimeException {

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
