
package com.moham.cv_analyzer.model;

import java.util.List;

public record CvProfileDraft(

        PersonalInfo personalInfo,
        String professionalSummary,
        List<String> skills,
        List<Experience> experiences,
        List<Training> trainings,
        List<Education> education,
        List<Certification> certifications,
        List<Language> languages ,
        ReviewStatus reviewStatus
)  {

    public record PersonalInfo(
            String fullName,
            String email,
            String phone,
            String location
    ) {}

    public record Experience(
            String company,
            String position,
            String startDate,
            String endDate,
            List<String> responsibilities,
            List<String> technologies
    ) {}

    public record Education(
            String institution,
            String degree,
            String fieldOfStudy,
            String startDate,
            String endDate
    ) {}

    public record Certification(
            String name,
            String issuer,
            String date
    ) {}

    public record Training(
            String title,
            String institution,
            String location,
            String startDate,
            String endDate,
            List<String> topics,
            String practicalProject,
            String certificate
    ) {}

    public record Language(
            String name,
            String proficiency
    ) {}
    public enum ReviewStatus {
        PENDING,
        CONFIRMED
    }
}
