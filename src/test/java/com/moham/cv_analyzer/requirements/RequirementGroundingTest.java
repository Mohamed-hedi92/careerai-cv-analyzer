package com.moham.cv_analyzer.requirements;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequirementGroundingTest {

    private static final String JOB_AD = """
            Wir freuen uns auf Kollegen (w/m/d)
            die ein abgeschlossenes Informatik- oder Wirtschaftsinformatik-Studium oder
            entsprechende Berufserfahrung mitbringen mit sehr guten Kenntnissen in Java,
            SQL-Datenbanken, HTML, CSS und Javascript
            die Deutsch als Muttersprache sprechen oder mindestens C1-Level beherrschen.
            """;

    private static JobRequirement requirement(String text, String evidence) {
        return new JobRequirement(text, JobRequirement.Priority.MUST, JobRequirement.Category.OTHER, evidence);
    }

    @Test
    void keepsRequirementsWhoseQuoteOccursInTheAd() {
        RequirementGrounding.Result result = RequirementGrounding.filter(List.of(
                requirement("Java", "sehr guten Kenntnissen in Java"),
                requirement("Deutsch C1", "mindestens C1-Level beherrschen")
        ), JOB_AD, 40);

        assertEquals(2, result.grounded().size());
        assertEquals(0, result.discarded());
    }

    @Test
    void dropsInventedRequirements() {
        RequirementGrounding.Result result = RequirementGrounding.filter(List.of(
                requirement("Java", "sehr guten Kenntnissen in Java"),
                requirement("Kubernetes", "Erfahrung mit Kubernetes"),
                requirement("ISTQB", null)
        ), JOB_AD, 40);

        assertEquals(List.of("Java"), result.grounded().stream().map(JobRequirement::requirement).toList());
        assertEquals(2, result.discarded());
    }

    @Test
    void toleratesCaseHyphensQuotesLineBreaksAndFinalPunctuation() {
        RequirementGrounding.Result result = RequirementGrounding.filter(List.of(
                // non-breaking hyphen U+2011, different case
                requirement("Studium", "INFORMATIK- ODER WIRTSCHAFTSINFORMATIK‑STUDIUM"),
                // spans a line break in the ad, typographic quotes, trailing period
                requirement("Berufserfahrung", "„entsprechende Berufserfahrung mitbringen“."),
                requirement("C1", "mindestens C1‑Level")
        ), JOB_AD, 40);

        assertEquals(3, result.grounded().size(), result.toString());
    }

    @Test
    void rejectsTooShortQuotesAndBlankRequirements() {
        RequirementGrounding.Result result = RequirementGrounding.filter(List.of(
                requirement("Java", "Ja"),
                requirement(" ", "sehr guten Kenntnissen in Java")
        ), JOB_AD, 40);

        assertTrue(result.grounded().isEmpty());
        assertEquals(1, result.discarded());
    }

    @Test
    void removesDuplicatesAndCapsTheList() {
        List<JobRequirement> candidates = new ArrayList<>();
        candidates.add(requirement("Java", "Kenntnissen in Java"));
        candidates.add(requirement("java", "sehr guten Kenntnissen in Java"));
        candidates.add(requirement("CSS", "HTML, CSS und Javascript"));
        candidates.add(requirement("HTML", "HTML, CSS"));

        RequirementGrounding.Result result = RequirementGrounding.filter(candidates, JOB_AD, 2);

        assertEquals(List.of("Java", "CSS"), result.grounded().stream().map(JobRequirement::requirement).toList());
    }
}
