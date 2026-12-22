
package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.privacy.Pseudonymizer;

import com.moham.cv_analyzer.dto.CvProfileSummary;
import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.NoSuchElementException;

@Service
public class CvProfileService {

    private final CvProfileRepository repository;
    private final UserRepository userRepository;
    private final JsonMapper jsonMapper;

    public CvProfileService(
            CvProfileRepository repository,
            UserRepository userRepository
    ) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.jsonMapper = JsonMapper.builder().build();
    }

    /**
     * Largest profile JSON that a PUT may store. A real CV profile is a few
     * kilobytes; the whole profile goes to the AI with every cover letter.
     */
    public static final int MAX_PROFILE_JSON_LENGTH = 50_000;

    @Transactional
    public CvProfile saveProfile(CvProfileDraft draft, String email) {
        AppUser owner = findOwner(email);

        try {
            String profileJson = jsonMapper.writeValueAsString(draft);

            CvProfile profile = new CvProfile(profileJson, owner);

            return repository.save(profile);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Das CV-Profil konnte nicht gespeichert werden.", e
            );
        }
    }

    @Transactional(readOnly = true)
    public CvProfileDraft getProfile(Long id, String email) {

        AppUser owner = findOwner(email);

        CvProfile profile = repository.findByIdAndOwner_Id(
                id,
                owner.getId()
        ).orElseThrow(() -> new NoSuchElementException(
                "CV profile not found: " + id
        ));

        try {
            return jsonMapper.readValue(
                    profile.getProfileData(),
                    CvProfileDraft.class
            );

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Das gespeicherte CV-Profil konnte nicht gelesen werden.", e
            );
        }
    }

    @Transactional(readOnly = true)
    public CvProfileDraft getConfirmedProfile(Long id, String email) {
        CvProfileDraft profile = getProfile(id, email);

        if (profile.reviewStatus() != CvProfileDraft.ReviewStatus.CONFIRMED) {
            throw new CvProfileNotConfirmedException(
                    "Bitte bestätige zuerst dein CV-Profil."
            );
        }

        return profile;
    }
    @Transactional
    public CvProfile updateProfile(
            Long id,
            CvProfileDraft updatedDraft,
            String email
    ) {
        AppUser owner = findOwner(email);

        CvProfile existingProfile = repository.findByIdAndOwner_Id(
                id,
                owner.getId()
        ).orElseThrow(() -> new NoSuchElementException(
                "CV profile not found: " + id
        ));

        try {
            CvProfileDraft pendingDraft = new CvProfileDraft(
                    updatedDraft.personalInfo(),
                    updatedDraft.professionalSummary(),
                    updatedDraft.skills(),
                    updatedDraft.experiences(),
                    updatedDraft.trainings(),
                    updatedDraft.education(),
                    updatedDraft.certifications(),
                    updatedDraft.languages(),
                    CvProfileDraft.ReviewStatus.PENDING
            );

            String updatedJson = jsonMapper.writeValueAsString(pendingDraft);
            if (updatedJson.length() > MAX_PROFILE_JSON_LENGTH) {
                throw new ProfileTooLargeException("Das Profil ist zu groß (max. "
                        + String.format(java.util.Locale.GERMANY, "%,d", MAX_PROFILE_JSON_LENGTH)
                        + " Zeichen). Kürze lange Texte.");
            }

            existingProfile.setProfileData(updatedJson);

            return repository.save(existingProfile);

        } catch (ProfileTooLargeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Das CV-Profil konnte nicht aktualisiert werden.", e
            );
        }
    }

    @Transactional
    public CvProfile confirmProfile(Long id, String email) {

        AppUser owner = findOwner(email);

        CvProfile existingProfile = repository.findByIdAndOwner_Id(
                id,
                owner.getId()
        ).orElseThrow(() -> new NoSuchElementException(
                "CV profile not found: " + id
        ));

        try {
            CvProfileDraft draft = jsonMapper.readValue(
                    existingProfile.getProfileData(),
                    CvProfileDraft.class
            );

            CvProfileDraft confirmedDraft = new CvProfileDraft(
                    draft.personalInfo(),
                    draft.professionalSummary(),
                    draft.skills(),
                    draft.experiences(),
                    draft.trainings(),
                    draft.education(),
                    draft.certifications(),
                    draft.languages(),
                    CvProfileDraft.ReviewStatus.CONFIRMED
            );

            String confirmedJson = jsonMapper.writeValueAsString(confirmedDraft);

            existingProfile.setProfileData(confirmedJson);

            return repository.save(existingProfile);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Das CV-Profil konnte nicht bestätigt werden.", e
            );
        }
    }

    /**
     * Placeholders for the personal data the app already knows about this
     * user: the account e-mail and name, contacts, employers and schools of
     * every stored profile. Used before a CV goes to the AI. Profiles that
     * cannot be read are skipped.
     */
    @Transactional(readOnly = true)
    public Pseudonymizer pseudonymizerFor(String email) {
        Pseudonymizer pseudonymizer = new Pseudonymizer().addEmail(email);
        AppUser owner = findOwner(email);
        for (CvProfile stored : repository.findByOwner_IdOrderByCreatedAtDescIdDesc(owner.getId())) {
            try {
                pseudonymizer.addProfile(jsonMapper.readValue(stored.getProfileData(), CvProfileDraft.class));
            } catch (Exception e) {
                // Unreadable profile: nothing to learn from it.
            }
        }
        return pseudonymizer;
    }

    /**
     * Profiles of the authenticated user only, newest first. A stored
     * profile that cannot be parsed is still listed (so it can be deleted),
     * without name and status.
     */
    @Transactional(readOnly = true)
    public List<CvProfileSummary> listProfiles(String email) {
        AppUser owner = findOwner(email);

        return repository.findByOwner_IdOrderByCreatedAtDescIdDesc(owner.getId())
                .stream()
                .map(this::toSummary)
                .toList();
    }

    /**
     * Deletes a profile of the authenticated user. A profile of another user
     * is reported as not found, exactly like a missing one, so the response
     * does not reveal whether that id exists.
     */
    @Transactional
    public void deleteProfile(Long id, String email) {
        AppUser owner = findOwner(email);

        CvProfile profile = repository.findByIdAndOwner_Id(
                id,
                owner.getId()
        ).orElseThrow(() -> new NoSuchElementException(
                "CV profile not found: " + id
        ));

        repository.delete(profile);
    }

    private CvProfileSummary toSummary(CvProfile profile) {
        try {
            CvProfileDraft draft = jsonMapper.readValue(
                    profile.getProfileData(),
                    CvProfileDraft.class
            );

            String fullName = draft.personalInfo() == null
                    ? null
                    : draft.personalInfo().fullName();

            return new CvProfileSummary(
                    profile.getId(),
                    profile.getCreatedAt(),
                    fullName,
                    draft.reviewStatus()
            );

        } catch (Exception e) {
            return new CvProfileSummary(
                    profile.getId(),
                    profile.getCreatedAt(),
                    null,
                    null
            );
        }
    }

    private AppUser findOwner(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NoSuchElementException(
                        "Angemeldeter Benutzer nicht gefunden."
                ));
    }
}
