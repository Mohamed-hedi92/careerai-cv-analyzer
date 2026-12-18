
package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.dto.CvProfileSummary;
import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CvProfileServiceTest {

    private static final String EMAIL = "test@example.com";
    private static final Long USER_ID = 1L;

    @Mock
    private CvProfileRepository repository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AppUser owner;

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

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(owner));

        lenient().when(owner.getId()).thenReturn(USER_ID);
    }

    @Test
    void saveProfileShouldSaveProfileWithOwner() {
        when(repository.save(any(CvProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CvProfile result = cvProfileService.saveProfile(draft, EMAIL);

        assertNotNull(result);
        assertNotNull(result.getProfileData());
        assertEquals(owner, result.getOwner());

        verify(repository).save(any(CvProfile.class));
    }

    @Test
    void getProfileShouldReturnOwnProfile() throws Exception {
        String json = tools.jackson.databind.json.JsonMapper.builder()
                .build()
                .writeValueAsString(draft);

        CvProfile profile = new CvProfile(json, owner);

        when(repository.findByIdAndOwner_Id(1L, USER_ID))
                .thenReturn(Optional.of(profile));

        CvProfileDraft result =
                cvProfileService.getProfile(1L, EMAIL);

        assertEquals("Max Muster", result.personalInfo().fullName());
        assertEquals(
                CvProfileDraft.ReviewStatus.PENDING,
                result.reviewStatus()
        );

        verify(repository).findByIdAndOwner_Id(1L, USER_ID);
    }

    @Test
    void updateProfileShouldResetReviewStatusToPending() throws Exception {
        CvProfile existingProfile = new CvProfile("{}", owner);

        when(repository.findByIdAndOwner_Id(1L, USER_ID))
                .thenReturn(Optional.of(existingProfile));

        when(repository.save(any(CvProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CvProfile result =
                cvProfileService.updateProfile(1L, draft, EMAIL);

        CvProfileDraft savedDraft =
                tools.jackson.databind.json.JsonMapper.builder()
                        .build()
                        .readValue(result.getProfileData(), CvProfileDraft.class);

        assertEquals(
                CvProfileDraft.ReviewStatus.PENDING,
                savedDraft.reviewStatus()
        );

        verify(repository).findByIdAndOwner_Id(1L, USER_ID);
    }

    @Test
    void updateProfileRejectsAProfileThatIsTooLarge() {
        CvProfile existingProfile = new CvProfile("{}", owner);
        when(repository.findByIdAndOwner_Id(1L, USER_ID)).thenReturn(Optional.of(existingProfile));
        CvProfileDraft huge = new CvProfileDraft(draft.personalInfo(),
                "x".repeat(CvProfileService.MAX_PROFILE_JSON_LENGTH), draft.skills(), List.of(), List.of(),
                List.of(), List.of(), List.of(), CvProfileDraft.ReviewStatus.PENDING);

        ProfileTooLargeException e = assertThrows(ProfileTooLargeException.class,
                () -> cvProfileService.updateProfile(1L, huge, EMAIL));

        assertTrue(e.getMessage().startsWith("Das Profil ist zu groß"), e.getMessage());
        verify(repository, never()).save(any());
        assertEquals("{}", existingProfile.getProfileData());
    }

    @Test
    void confirmProfileShouldSetReviewStatusToConfirmed() throws Exception {
        tools.jackson.databind.json.JsonMapper mapper =
                tools.jackson.databind.json.JsonMapper.builder().build();

        CvProfile existingProfile = new CvProfile(
                mapper.writeValueAsString(draft),
                owner
        );

        when(repository.findByIdAndOwner_Id(1L, USER_ID))
                .thenReturn(Optional.of(existingProfile));

        when(repository.save(any(CvProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CvProfile result =
                cvProfileService.confirmProfile(1L, EMAIL);

        CvProfileDraft confirmedDraft =
                mapper.readValue(result.getProfileData(), CvProfileDraft.class);

        assertEquals(
                CvProfileDraft.ReviewStatus.CONFIRMED,
                confirmedDraft.reviewStatus()
        );
    }

    @Test
    void getProfileShouldThrowExceptionWhenProfileDoesNotExist() {
        when(repository.findByIdAndOwner_Id(99L, USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                NoSuchElementException.class,
                () -> cvProfileService.getProfile(99L, EMAIL)
        );
    }

    @Test
    void getProfileShouldNotReturnProfileOwnedByAnotherUser() {
        when(repository.findByIdAndOwner_Id(1L, USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                NoSuchElementException.class,
                () -> cvProfileService.getProfile(1L, EMAIL)
        );
    }

    @Test
    void getConfirmedProfileShouldReturnConfirmedProfile() throws Exception {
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

        tools.jackson.databind.json.JsonMapper mapper =
                tools.jackson.databind.json.JsonMapper.builder().build();

        CvProfile profile = new CvProfile(
                mapper.writeValueAsString(confirmedDraft),
                owner
        );

        when(repository.findByIdAndOwner_Id(1L, USER_ID))
                .thenReturn(Optional.of(profile));

        CvProfileDraft result =
                cvProfileService.getConfirmedProfile(1L, EMAIL);

        assertEquals(
                CvProfileDraft.ReviewStatus.CONFIRMED,
                result.reviewStatus()
        );
    }

    @Test
    void getConfirmedProfileShouldRejectPendingProfile() throws Exception {
        tools.jackson.databind.json.JsonMapper mapper =
                tools.jackson.databind.json.JsonMapper.builder().build();

        CvProfile profile = new CvProfile(
                mapper.writeValueAsString(draft),
                owner
        );

        when(repository.findByIdAndOwner_Id(1L, USER_ID))
                .thenReturn(Optional.of(profile));

        assertThrows(
                CvProfileNotConfirmedException.class,
                () -> cvProfileService.getConfirmedProfile(1L, EMAIL)
        );
    }

    @Test
    void getConfirmedProfileShouldRejectProfileOwnedByAnotherUser() {
        when(repository.findByIdAndOwner_Id(99L, USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                NoSuchElementException.class,
                () -> cvProfileService.getConfirmedProfile(99L, EMAIL)
        );
    }

    @Test
    void listProfilesShouldReturnSummariesOfOwnerNewestFirst() throws Exception {
        String pendingJson = tools.jackson.databind.json.JsonMapper.builder()
                .build()
                .writeValueAsString(draft);

        CvProfile newer = mock(CvProfile.class);
        when(newer.getId()).thenReturn(8L);
        when(newer.getCreatedAt()).thenReturn(Instant.parse("2026-12-15T10:00:00Z"));
        when(newer.getProfileData()).thenReturn(pendingJson);

        CvProfile older = mock(CvProfile.class);
        when(older.getId()).thenReturn(3L);
        when(older.getCreatedAt()).thenReturn(Instant.parse("2026-12-01T10:00:00Z"));
        when(older.getProfileData()).thenReturn(pendingJson.replace("PENDING", "CONFIRMED"));

        when(repository.findByOwner_IdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(newer, older));

        List<CvProfileSummary> result = cvProfileService.listProfiles(EMAIL);

        assertEquals(2, result.size());
        assertEquals(8L, result.get(0).id());
        assertEquals("Max Muster", result.get(0).fullName());
        assertEquals(CvProfileDraft.ReviewStatus.PENDING, result.get(0).reviewStatus());
        assertEquals(3L, result.get(1).id());
        assertEquals(CvProfileDraft.ReviewStatus.CONFIRMED, result.get(1).reviewStatus());

        verify(repository).findByOwner_IdOrderByCreatedAtDescIdDesc(USER_ID);
    }

    @Test
    void listProfilesShouldKeepUnreadableProfileSoItCanBeDeleted() {
        CvProfile broken = mock(CvProfile.class);
        when(broken.getId()).thenReturn(4L);
        when(broken.getCreatedAt()).thenReturn(Instant.parse("2026-12-01T10:00:00Z"));
        when(broken.getProfileData()).thenReturn("not json");

        when(repository.findByOwner_IdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(broken));

        List<CvProfileSummary> result = cvProfileService.listProfiles(EMAIL);

        assertEquals(1, result.size());
        assertEquals(4L, result.get(0).id());
        assertNull(result.get(0).fullName());
        assertNull(result.get(0).reviewStatus());
    }

    @Test
    void deleteProfileShouldDeleteOwnProfile() {
        CvProfile profile = new CvProfile("{}", owner);

        when(repository.findByIdAndOwner_Id(5L, USER_ID))
                .thenReturn(Optional.of(profile));

        cvProfileService.deleteProfile(5L, EMAIL);

        verify(repository).delete(profile);
    }

    @Test
    void deleteProfileShouldNotDeleteProfileOfAnotherUser() {
        when(repository.findByIdAndOwner_Id(99L, USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                NoSuchElementException.class,
                () -> cvProfileService.deleteProfile(99L, EMAIL)
        );

        verify(repository, never()).delete(any(CvProfile.class));
    }
}
