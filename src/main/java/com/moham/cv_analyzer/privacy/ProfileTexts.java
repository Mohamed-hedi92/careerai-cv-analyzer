package com.moham.cv_analyzer.privacy;

import com.moham.cv_analyzer.model.CvProfileDraft;

import java.util.List;
import java.util.function.UnaryOperator;

/** Applies a text function to every text of a CV profile (masking, unmasking). */
public final class ProfileTexts {

    private ProfileTexts() {
    }

    public static CvProfileDraft map(CvProfileDraft profile, UnaryOperator<String> f) {
        if (profile == null) {
            return null;
        }
        CvProfileDraft.PersonalInfo info = profile.personalInfo();
        return new CvProfileDraft(
                info == null ? null : new CvProfileDraft.PersonalInfo(
                        f.apply(info.fullName()), f.apply(info.email()),
                        f.apply(info.phone()), f.apply(info.location())),
                f.apply(profile.professionalSummary()),
                texts(profile.skills(), f),
                list(profile.experiences(), e -> new CvProfileDraft.Experience(
                        f.apply(e.company()), f.apply(e.position()),
                        f.apply(e.startDate()), f.apply(e.endDate()),
                        texts(e.responsibilities(), f), texts(e.technologies(), f))),
                list(profile.trainings(), t -> new CvProfileDraft.Training(
                        f.apply(t.title()), f.apply(t.institution()), f.apply(t.location()),
                        f.apply(t.startDate()), f.apply(t.endDate()),
                        texts(t.topics(), f), f.apply(t.practicalProject()), f.apply(t.certificate()))),
                list(profile.education(), e -> new CvProfileDraft.Education(
                        f.apply(e.institution()), f.apply(e.degree()), f.apply(e.fieldOfStudy()),
                        f.apply(e.startDate()), f.apply(e.endDate()))),
                list(profile.certifications(), c -> new CvProfileDraft.Certification(
                        f.apply(c.name()), f.apply(c.issuer()), f.apply(c.date()))),
                list(profile.languages(), l -> new CvProfileDraft.Language(
                        f.apply(l.name()), f.apply(l.proficiency()))),
                profile.reviewStatus()
        );
    }

    private static List<String> texts(List<String> values, UnaryOperator<String> f) {
        return values == null ? null : values.stream().map(v -> v == null ? null : f.apply(v)).toList();
    }

    private static <T> List<T> list(List<T> values, UnaryOperator<T> f) {
        return values == null ? null : values.stream().map(v -> v == null ? null : f.apply(v)).toList();
    }
}
