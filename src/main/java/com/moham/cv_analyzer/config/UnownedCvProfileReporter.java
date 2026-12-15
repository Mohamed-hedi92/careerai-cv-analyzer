package com.moham.cv_analyzer.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Read-only notice when CV rows have no owner.
 * Outstanding mapping split: {@code CvProfile.owner} is {@code nullable = false}
 * while {@code cv_profiles.owner_id} may stay NULL until owners are mapped by hand.
 * This reporter never assigns, updates, or deletes rows.
 */
@Component
public class UnownedCvProfileReporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UnownedCvProfileReporter.class);

    private final JdbcTemplate jdbcTemplate;

    public UnownedCvProfileReporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            Integer unowned = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM cv_profiles WHERE owner_id IS NULL",
                    Integer.class
            );
            if (unowned != null && unowned > 0) {
                log.warn(
                        "Outstanding: {} cv_profiles row(s) have NULL owner_id. "
                                + "CvProfile.owner remains required (nullable=false). "
                                + "Map owners manually — do not assign an arbitrary user. "
                                + "Keep spring.jpa.hibernate.ddl-auto=none until unowned=0.",
                        unowned
                );
            }
        } catch (DataAccessException exception) {
            log.debug("Skipping unowned CV profile count: {}", exception.getMessage());
        }
    }
}
