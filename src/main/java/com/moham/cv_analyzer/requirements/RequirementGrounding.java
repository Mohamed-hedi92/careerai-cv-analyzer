package com.moham.cv_analyzer.requirements;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps only requirements whose evidence quote really occurs in the job
 * advertisement. The model is told to quote verbatim; this check makes sure
 * it did, instead of trusting it.
 *
 * <p>The comparison ignores differences that do not change the meaning:
 * letter case, kinds of hyphens and dashes, quotation marks, soft hyphens and
 * runs of whitespace (including line breaks and no-break spaces).
 */
public final class RequirementGrounding {

    /** Shorter quotes ("Java") prove too little about where they came from. */
    static final int MIN_EVIDENCE_LENGTH = 3;

    public record Result(List<JobRequirement> grounded, int discarded) {
    }

    private RequirementGrounding() {
    }

    public static Result filter(List<JobRequirement> candidates, String jobAdvertisement, int maxRequirements) {
        String normalizedAd = normalize(jobAdvertisement);
        List<JobRequirement> grounded = new ArrayList<>();
        Set<String> seenRequirements = new HashSet<>();
        int discarded = 0;

        for (JobRequirement candidate : candidates == null ? List.<JobRequirement>of() : candidates) {
            if (candidate == null || isBlank(candidate.requirement())) {
                continue;
            }

            String evidence = normalize(candidate.evidence());
            if (evidence.length() < MIN_EVIDENCE_LENGTH || !normalizedAd.contains(evidence)) {
                discarded++;
                continue;
            }

            String key = normalize(candidate.requirement());
            if (!seenRequirements.add(key)) {
                continue;
            }

            if (grounded.size() < maxRequirements) {
                grounded.add(candidate);
            }
        }

        return new Result(List.copyOf(grounded), discarded);
    }

    public static String normalize(String text) {
        if (text == null) {
            return "";
        }

        String normalized = text
                .replace("­", "")
                .replaceAll("[‐‑‒–—−]", "-")
                .replaceAll("[\"'“”„‘’‚«»]", "")
                .replaceAll("[\\s  ]+", " ")
                .toLowerCase(Locale.ROOT)
                .trim();

        // A quote often ends where the sentence ends; the final punctuation
        // is not part of the requirement.
        return normalized.replaceAll("[\\s.,;:!]+$", "");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
