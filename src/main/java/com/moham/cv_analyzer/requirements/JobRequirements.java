package com.moham.cv_analyzer.requirements;

import java.util.List;

/**
 * Result of the requirement extraction.
 *
 * @param discardedWithoutEvidence requirements the model returned whose quote
 *                                 does not occur in the advertisement; they
 *                                 were dropped as possibly invented
 */
public record JobRequirements(
        String jobTitle,
        String company,
        List<JobRequirement> requirements,
        int discardedWithoutEvidence
) {
}
