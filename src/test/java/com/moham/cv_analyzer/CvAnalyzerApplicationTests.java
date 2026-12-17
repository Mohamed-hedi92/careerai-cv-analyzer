package com.moham.cv_analyzer;

import com.moham.cv_analyzer.model.AppUser;
import com.moham.cv_analyzer.model.CvProfile;
import com.moham.cv_analyzer.repository.CvProfileRepository;
import com.moham.cv_analyzer.repository.UserRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class CvAnalyzerApplicationTests {

	private static final EmbeddedPostgres POSTGRES = startPostgres();

	@Autowired
	private JdbcTemplate jdbcTemplate;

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
	void contextLoadsAgainstMigratedSchema() {
		Integer applied = jdbcTemplate.queryForObject(
				"""
				SELECT COUNT(*)
				FROM flyway_schema_history
				WHERE success = TRUE
				AND version IN ('1', '2', '3', '4')
				""",
				Integer.class);
		assertEquals(4, applied);
	}

	@Test
	@Transactional
	void jpaCanPersistProfileOwnedByUser() {
		AppUser owner = userRepository.save(new AppUser("jpa-owner@example.com", "not-a-real-hash"));
		CvProfile saved = cvProfileRepository.save(new CvProfile("{\"reviewStatus\":\"PENDING\"}", owner));

		assertTrue(cvProfileRepository.findByIdAndOwner_Id(saved.getId(), owner.getId()).isPresent());
	}

	private static EmbeddedPostgres startPostgres() {
		try {
			return EmbeddedPostgres.start();
		} catch (IOException exception) {
			throw new IllegalStateException("Unable to start throwaway PostgreSQL for tests", exception);
		}
	}

}
