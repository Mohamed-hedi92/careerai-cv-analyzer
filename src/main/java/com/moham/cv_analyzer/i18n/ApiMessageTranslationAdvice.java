package com.moham.cv_analyzer.i18n;

import com.moham.cv_analyzer.dto.CoverLetterResponse;
import com.moham.cv_analyzer.model.AnalysisResult;

import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts the API's messages into English when the request asks for it
 * ({@code Accept-Language: en}): the "error" and "message" texts of JSON
 * answers, the warnings under a cover letter and the analysis disclaimer.
 * Content written by the AI or by the user is left as it is.
 */
@RestControllerAdvice
public class ApiMessageTranslationAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(
            Object body,
            MethodParameter returnType,
            MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType,
            ServerHttpRequest request,
            ServerHttpResponse response
    ) {
        if (body == null
                || !(request instanceof ServletServerHttpRequest servletRequest)
                || !ApiMessages.wantsEnglish(servletRequest.getServletRequest())) {
            return body;
        }
        return translate(body);
    }

    static Object translate(Object body) {
        if (body instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> copy.put(key, translateEntry(key, value)));
            return copy;
        }
        if (body instanceof CoverLetterResponse letter) {
            return new CoverLetterResponse(letter.coverLetter(), translateAll(letter.warnings()), letter.corrections());
        }
        if (body instanceof AnalysisResult result) {
            return new AnalysisResult(
                    result.matchScore(),
                    result.matchingSkills(),
                    result.gaps(),
                    result.suggestions(),
                    ApiMessages.toEnglish(result.disclaimer())
            );
        }
        return body;
    }

    private static Object translateEntry(Object key, Object value) {
        if (value instanceof String text && ("error".equals(key) || "message".equals(key))) {
            return ApiMessages.toEnglish(text);
        }
        // Field errors of a form: {"fields": {"email": "Bitte gib ..."}}
        if ("fields".equals(key) && value instanceof Map<?, ?> fields) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            fields.forEach((field, message) -> copy.put(field,
                    message instanceof String text ? ApiMessages.toEnglish(text) : message));
            return copy;
        }
        return value;
    }

    private static List<String> translateAll(List<String> messages) {
        return messages == null ? null : messages.stream().map(ApiMessages::toEnglish).toList();
    }
}
