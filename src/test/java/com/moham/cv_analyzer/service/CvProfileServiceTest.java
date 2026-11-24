package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.repository.CvProfileRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CvProfileServiceTest {

    @Mock
    private CvProfileRepository repository;

    @InjectMocks
    private CvProfileService cvProfileService;

    private CvProfileDraft draft;

    @BeforeEach
    void setUp() {
        draft = new CvProfileDraft(
                new CvProfileDraft.PersonalInfo(
                        "Max Muster",
                        "max@example.com",
                        "+49 123456",
                        "Bonn"
                ),
                "Java Backend Developer",
                List.of("Java", "Spring Boot"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                CvProfileDraft.ReviewStatus.PENDING
        );
    }

    @Test
    void saveProfileShouldSaveProfile() {
        when(repository.save(any(CvProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CvProfile result = cvProfileService.saveProfile(draft);

        assertNotNull(result);
        assertNotNull(result.getProfileData());
        verify(repository).save(any(CvProfile.class));
    }

    @Test
    void getProfileShouldReturnProfile() throws Exception {
        CvProfile profile = new CvProfile(
                tools.jackson.databind.json.JsonMapper.builder()
                        .build()
                        .writeValueAsString(draft)
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(profile));

        CvProfileDraft result = cvProfileService.getProfile(1L);

        assertEquals("Max Muster", result.personalInfo().fullName());
        assertEquals(
                CvProfileDraft.ReviewStatus.PENDING,
                result.reviewStatus()
        );
    }

    @Test
    void updateProfileShouldResetReviewStatusToPending() throws Exception {
        CvProfile existingProfile = new CvProfile("{}");

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingProfile));

        when(repository.save(any(CvProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CvProfile result = cvProfileService.updateProfile(1L, draft);

        CvProfileDraft savedDraft =
                tools.jackson.databind.json.JsonMapper.builder()
                        .build()
                        .readValue(result.getProfileData(), CvProfileDraft.class);

        assertEquals(
                CvProfileDraft.ReviewStatus.PENDING,
                savedDraft.reviewStatus()
        );
    }

    @Test
    void confirmProfileShouldSetReviewStatusToConfirmed() throws Exception {
        tools.jackson.databind.json.JsonMapper mapper =
                tools.jackson.databind.json.JsonMapper.builder().build();

        CvProfile existingProfile = new CvProfile(
                mapper.writeValueAsString(draft)
        );

        when(repository.findById(1L))
                .thenReturn(Optional.of(existingProfile));

        when(repository.save(any(CvProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CvProfile result = cvProfileService.confirmProfile(1L);

        CvProfileDraft confirmedDraft =
                mapper.readValue(result.getProfileData(), CvProfileDraft.class);

        assertEquals(
                CvProfileDraft.ReviewStatus.CONFIRMED,
                confirmedDraft.reviewStatus()
        );
    }

    @Test
    void getProfileShouldThrowExceptionWhenProfileDoesNotExist() {
        when(repository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                NoSuchElementException.class,
                () -> cvProfileService.getProfile(99L)
        );
    }
}
