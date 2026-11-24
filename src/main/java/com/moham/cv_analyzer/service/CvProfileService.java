
package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.NoSuchElementException;

@Service
public class CvProfileService {

    private final CvProfileRepository repository;
    private final JsonMapper jsonMapper;

    public CvProfileService(CvProfileRepository repository) {
        this.repository = repository;
        this.jsonMapper = JsonMapper.builder().build();
    }

    @Transactional
    public CvProfile saveProfile(CvProfileDraft draft) {
        try {
            String profileJson = jsonMapper.writeValueAsString(draft);

            CvProfile profile = new CvProfile(profileJson);

            return repository.save(profile);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Could not save the CV profile.", e
            );
        }
    }

    @Transactional(readOnly = true)
    public CvProfileDraft getProfile(Long id) {

        CvProfile profile = repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException(
                        "CV profile not found: " + id
                ));

        try {
            return jsonMapper.readValue(
                    profile.getProfileData(),
                    CvProfileDraft.class
            );

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Could not read the stored CV profile.", e
            );
        }
    }


    @Transactional
    public CvProfile updateProfile(Long id, CvProfileDraft updatedDraft) {

        CvProfile existingProfile = repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException(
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

            existingProfile.setProfileData(updatedJson);

            return repository.save(existingProfile);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Could not update the CV profile.", e
            );
        }
    }

    @Transactional
    public CvProfile confirmProfile(Long id) {

        CvProfile existingProfile = repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException(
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
                    "Could not confirm the CV profile.", e
            );
        }
    }
}
