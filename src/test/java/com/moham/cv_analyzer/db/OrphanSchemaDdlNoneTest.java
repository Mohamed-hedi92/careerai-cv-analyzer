package com.moham.cv_analyzer.db;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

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
