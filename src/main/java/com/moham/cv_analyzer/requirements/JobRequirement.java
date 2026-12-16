package com.moham.cv_analyzer.requirements;

/**
 * One requirement of a job advertisement.
 *
 * @param requirement short description in the language of the advertisement
 * @param evidence    exact quote from the advertisement that states it
 */
public record JobRequirement(
        String requirement,
        Priority priority,
        Category category,
        String evidence
) {

    public enum Priority {
        MUST,
        NICE_TO_HAVE
    }

    public enum Category {
        TECHNOLOGY,
        EXPERIENCE,
        EDUCATION,
        LANGUAGE,
        SOFT_SKILL,
        OTHER
    }
}
