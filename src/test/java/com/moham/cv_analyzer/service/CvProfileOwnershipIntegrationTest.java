package com.moham.cv_analyzer.service;

import com.moham.cv_analyzer.dto.CvProfileSummary;
import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.CvProfileDraft;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Listing and deleting must only ever reach the caller's own profiles.
 * Runs against a real (throwaway) PostgreSQL with the Flyway schema, so the
 * derived queries are checked, not mocks.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CvProfileOwnershipIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();

    private static final String ALICE = "alice-owner@example.com";
    private static final String BOB = "bob-owner@example.com";

    @Autowired
    private CvProfileService cvProfileService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CvProfileRepository cvProfileRepository;

    @DynamicPropertySource
    static void registerDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:postgresql://localhost:" + POSTGRES.getPort() + "/postgres");
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @Test
    void listReturnsOnlyOwnProfilesNewestFirst() {
        createUsers();
        Long aliceFirst = cvProfileService.saveProfile(draft("Alice A"), ALICE).getId();
        Long aliceSecond = cvProfileService.saveProfile(draft("Alice B"), ALICE).getId();
        cvProfileService.saveProfile(draft("Bob"), BOB);

        List<CvProfileSummary> aliceProfiles = cvProfileService.listProfiles(ALICE);

        assertEquals(
                List.of(aliceSecond, aliceFirst),
                aliceProfiles.stream().map(CvProfileSummary::id).toList()
        );
        assertEquals("Alice B", aliceProfiles.get(0).fullName());
        assertEquals(CvProfileDraft.ReviewStatus.PENDING, aliceProfiles.get(0).reviewStatus());
    }

    @Test
    void deletingAnotherUsersProfileFailsAndKeepsIt() {
        createUsers();
        Long bobProfile = cvProfileService.saveProfile(draft("Bob"), BOB).getId();

        assertThrows(NoSuchElementException.class,
                () -> cvProfileService.deleteProfile(bobProfile, ALICE));

        assertTrue(cvProfileRepository.findById(bobProfile).isPresent());
        assertEquals(1, cvProfileService.listProfiles(BOB).size());
    }

    @Test
    void deletingOwnProfileRemovesIt() {
        createUsers();
        Long keep = cvProfileService.saveProfile(draft("Alice A"), ALICE).getId();
        Long remove = cvProfileService.saveProfile(draft("Alice B"), ALICE).getId();

        cvProfileService.deleteProfile(remove, ALICE);
        cvProfileRepository.flush();

        assertFalse(cvProfileRepository.findById(remove).isPresent());
        assertEquals(
                List.of(keep),
                cvProfileService.listProfiles(ALICE).stream().map(CvProfileSummary::id).toList()
        );
    }

    private void createUsers() {
        userRepository.save(new AppUser(ALICE, "not-a-real-hash"));
        userRepository.save(new AppUser(BOB, "not-a-real-hash"));
    }

    private static CvProfileDraft draft(String fullName) {
        return new CvProfileDraft(
                new CvProfileDraft.PersonalInfo(fullName, null, null, null),
                null,
                List.of("Java"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                CvProfileDraft.ReviewStatus.PENDING
        );
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start throwaway PostgreSQL for tests", exception);
        }
    }
}
