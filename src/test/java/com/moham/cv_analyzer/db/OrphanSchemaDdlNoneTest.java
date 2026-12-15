package com.moham.cv_analyzer.db;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import com.moham.cv_analyzer.service.CvProfileService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Outstanding mapping split: unowned rows leave owner_id nullable while
 * {@code CvProfile.owner} is {@code nullable = false}. Production keeps
 * {@code ddl-auto=none} so startup still works and new owned profiles persist.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=none")
class OrphanSchemaDdlNoneTest {

    private static final EmbeddedPostgres POSTGRES = startSeededPostgres();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CvProfileRepository cvProfileRepository;

    @Autowired
    private CvProfileService cvProfileService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void registerDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:postgresql://localhost:" + POSTGRES.getPort() + "/postgres");
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    @Test
    @Transactional
    void jpaCanPersistANewOwnedProfileWhileOrphansRemain() {
        AppUser owner = userRepository.save(
                new AppUser("orphan-jpa@example.com", "not-a-real-hash")
        );
        CvProfile saved = cvProfileRepository.save(
                new CvProfile("{\"reviewStatus\":\"PENDING\"}", owner)
        );
        assertTrue(cvProfileRepository.findByIdAndOwner_Id(saved.getId(), owner.getId()).isPresent());
    }

    @Test
    @Transactional
    void unownedProfileIsNotReadableByAnyUserIncludingUserOne() {
        Long orphanId = jdbcTemplate.queryForObject(
                "SELECT id FROM cv_profiles WHERE owner_id IS NULL",
                Long.class
        );
        AppUser otherUser = userRepository.save(
                new AppUser("orphan-reader@example.com", "not-a-real-hash")
        );

        // user-one@example.com is the seeded user with id 1: the account the
        // original V2 would have handed every unowned CV to.
        for (String email : new String[]{"user-one@example.com", otherUser.getEmail()}) {
            assertThrows(NoSuchElementException.class,
                    () -> cvProfileService.getProfile(orphanId, email));
            assertThrows(NoSuchElementException.class,
                    () -> cvProfileService.getConfirmedProfile(orphanId, email));
        }

        Integer stillUnowned = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cv_profiles WHERE owner_id IS NULL",
                Integer.class
        );
        assertEquals(1, stillUnowned);
    }

    private static EmbeddedPostgres startSeededPostgres() {
        try {
            EmbeddedPostgres postgres = EmbeddedPostgres.start();
            FlywayTestSupport.seedLegacyUnownedSchema(postgres.getPostgresDatabase());
            return postgres;
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to seed throwaway PostgreSQL", exception);
        }
    }
}
