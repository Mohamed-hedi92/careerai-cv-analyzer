package com.moham.cv_analyzer.llm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LlmChatClientRetryAfterTest {

    @Test
    void readsSecondsWithAndWithoutDecimals() {
        assertEquals(2.0, LlmChatClient.parseRetryAfter("2"));
        assertEquals(7.66, LlmChatClient.parseRetryAfter(" 7.66 "));
    }

    @Test
    void ignoresMissingOrUnreadableValues() {
        assertNull(LlmChatClient.parseRetryAfter(null));
        assertNull(LlmChatClient.parseRetryAfter(""));
        assertNull(LlmChatClient.parseRetryAfter("Wed, 16 Dec 2026 10:00:00 GMT"));
        assertNull(LlmChatClient.parseRetryAfter("-1"));
    }
}
