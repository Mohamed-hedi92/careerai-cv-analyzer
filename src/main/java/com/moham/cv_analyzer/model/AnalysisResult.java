package com.moham.cv_analyzer.model;

import com.fasterxml.jackson.annotation.JsonCreator; // ← NEU (Jackson behält dieses Package auch in Version 3!)

import java.util.List;

public record AnalysisResult(
        int matchScore,
        List<MatchingSkill> matchingSkills,
        List<Gap> gaps,
        List<Suggestion> suggestions,
        String disclaimer) {

    public record MatchingSkill(
            String skill,
            String evidence) {}

    public record Gap(
            String requirement,
            String reason,
            GapStatus status) {} // ← NEU: Status-Feld

    /**
     * Status eines Gaps.
     * Domänenregel: Der CV allein kann nie BEWEISEN, dass eine Fähigkeit fehlt.
     * Deshalb gibt es bewusst kein CONFIRMED_MISSING – der Prompt bittet das LLM
     * darum, und dieser Code erzwingt es (Defense in Depth).
     */
    public enum GapStatus {
        NOT_DOCUMENTED,
        UNCLEAR;

        /**
         * Robuste Übersetzung der LLM-Ausgabe:
         * - case-insensitive ("not_documented" funktioniert)
         * - CONFIRMED_MISSING wird auf UNCLEAR abgebildet (ehrliche Obergrenze)
         * - unbekannte Werte werden zu null (kein Badge im Frontend, kein Crash)
         */
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING) // ← NEU
        public static GapStatus from(String value) {
            if (value == null) {
                return null;
            }
            String normalized = value.trim().toUpperCase();
            if ("CONFIRMED_MISSING".equals(normalized)) {
                return UNCLEAR; // Domänenregel erzwingen
            }
            try {
                return valueOf(normalized);
            } catch (IllegalArgumentException e) {
                return null; // unbekannter Wert → nicht abstürzen
            }
        }
    }

    public record Suggestion(
            String title,
            String detail) {}
}