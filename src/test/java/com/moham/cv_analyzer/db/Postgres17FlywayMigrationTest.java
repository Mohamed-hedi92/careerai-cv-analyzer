package com.moham.cv_analyzer.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@EnabledIf("dockerAvailable")
class Postgres17FlywayMigrationTest {

    static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Test
    void freshDatabaseCreatesUsersAndOwnedProfiles() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {

                assertTrue(FlywayTestSupport.tableExists(connection, "app_users"));
                assertTrue(FlywayTestSupport.tableExists(connection, "cv_profiles"));
                assertTrue(FlywayTestSupport.constraintExists(connection, "uk_app_users_email"));
                assertTrue(FlywayTestSupport.constraintExists(connection, "fk_cv_profiles_owner"));
                assertTrue(FlywayTestSupport.indexExists(connection, "idx_cv_profiles_owner_id"));
                assertFalse(FlywayTestSupport.isOwnerIdNullable(connection));

                statement.executeUpdate("""
                        INSERT INTO app_users (email, password_hash, created_at)
                        VALUES ('owner@example.com', 'hash', NOW())
                        """);
                statement.executeUpdate("""
                        INSERT INTO cv_profiles (profile_data, created_at, owner_id)
                        VALUES ('{"reviewStatus":"PENDING"}', NOW(), 1)
                        """);

                try {
                    statement.executeUpdate("""
                            INSERT INTO cv_profiles (profile_data, created_at, owner_id)
                            VALUES ('{"reviewStatus":"PENDING"}', NOW(), 999)
                            """);
                    fail("Expected foreign key to reject unknown owner_id");
                } catch (SQLException expected) {
                    assertTrue(expected.getSQLState().startsWith("23"));
                }

                try {
                    statement.executeUpdate("""
                            INSERT INTO cv_profiles (profile_data, created_at)
                            VALUES ('{"reviewStatus":"PENDING"}', NOW())
                            """);
                    fail("Expected NOT NULL to reject profiles without owner_id");
                } catch (SQLException expected) {
                    assertTrue(expected.getSQLState().startsWith("23"));
                }
            }
        }
    }

    @Test
    void legacyUnownedProfilesArePreservedAndNotAssignedToUserOne() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            FlywayTestSupport.seedLegacyUnownedSchema(dataSource);
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement();
                 var profiles = statement.executeQuery(
                         "SELECT owner_id, profile_data FROM cv_profiles")) {
                assertTrue(profiles.next());
                assertEquals("{\"fullName\":\"Unowned\"}", profiles.getString("profile_data"));
                assertEquals(0, profiles.getInt("owner_id"));
                assertTrue(profiles.wasNull());
                assertFalse(profiles.next());
                assertTrue(FlywayTestSupport.isOwnerIdNullable(connection));
                assertEquals(0, FlywayTestSupport.countOwnedByUserOne(connection));
            }
        }
    }

    @Test
    void completeExistingSchemaIsUnchanged() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            FlywayTestSupport.seedCompleteOwnedSchema(dataSource);
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement();
                 var profiles = statement.executeQuery(
                         "SELECT owner_id, profile_data FROM cv_profiles")) {
                assertTrue(profiles.next());
                assertEquals(1, profiles.getLong("owner_id"));
                assertEquals("{\"reviewStatus\":\"CONFIRMED\"}", profiles.getString("profile_data"));
                assertFalse(profiles.next());
            }
        }
    }

    @Test
    void migrateTwiceDoesNotChangeRowCounts() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            Flyway flyway = FlywayTestSupport.flyway(dataSource);
            flyway.migrate();
            int afterFirst;
            try (Connection connection = dataSource.getConnection()) {
                afterFirst = FlywayTestSupport.countProfiles(connection);
            }
            flyway.migrate();
            try (Connection connection = dataSource.getConnection()) {
                assertEquals(afterFirst, FlywayTestSupport.countProfiles(connection));
            }
        }
    }

    @Test
    void validateFailsOnOldV2ChecksumAndDoesNotRepair() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            Flyway flyway = FlywayTestSupport.flyway(dataSource);
            flyway.migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate(
                        "UPDATE flyway_schema_history SET checksum = 1 WHERE version = '2'"
                );
            }

            Flyway validating = FlywayTestSupport.flyway(dataSource);
            assertThrows(FlywayValidateException.class, validating::validate);
        }
    }

    @Test
    void exportedMigrationsFailValidateWhenHistoryCameFromOriginalV2Sql() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            FlywayTestSupport.replayOriginalV2OnLegacyUnownedSchema(dataSource);

            Integer originalChecksum;
            try (Connection connection = dataSource.getConnection()) {
                originalChecksum = FlywayTestSupport.checksumForVersion(connection, "2");
                assertNotNull(originalChecksum);
                assertNotEquals(1, originalChecksum.intValue());
                assertTrue(FlywayTestSupport.versionApplied(connection, "2"));
                assertFalse(FlywayTestSupport.versionApplied(connection, "3"));
                assertEquals("{\"fullName\":\"Unowned\"}", FlywayTestSupport.singleProfileData(connection));
                assertEquals(1L, FlywayTestSupport.singleProfileOwnerId(connection));
            }

            Flyway exported = FlywayTestSupport.flyway(dataSource);
            assertThrows(FlywayValidateException.class, exported::validate);
            assertThrows(FlywayValidateException.class, exported::migrate);

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.versionApplied(connection, "3"));
                assertEquals(originalChecksum, FlywayTestSupport.checksumForVersion(connection, "2"));
                assertEquals(1, FlywayTestSupport.countProfiles(connection));
                assertEquals("{\"fullName\":\"Unowned\"}", FlywayTestSupport.singleProfileData(connection));
                assertEquals(1L, FlywayTestSupport.singleProfileOwnerId(connection));
            }
        }
    }

    @Test
    void testOnlyRepairThenExportedV3AppliesWithoutChangingReplayedData() throws Exception {
        try (PostgreSQLContainer<?> postgres = postgres17()) {
            postgres.start();
            DataSource dataSource = dataSource(postgres);
            FlywayTestSupport.replayOriginalV2OnLegacyUnownedSchema(dataSource);

            String jsonBefore;
            Long ownerBefore;
            int profilesBefore;
            int usersBefore;
            try (Connection connection = dataSource.getConnection()) {
                jsonBefore = FlywayTestSupport.singleProfileData(connection);
                ownerBefore = FlywayTestSupport.singleProfileOwnerId(connection);
                profilesBefore = FlywayTestSupport.countProfiles(connection);
                usersBefore = FlywayTestSupport.countUsers(connection);
                assertFalse(FlywayTestSupport.versionApplied(connection, "3"));
            }

            Flyway exported = FlywayTestSupport.flyway(dataSource);
            // Explicit repair in this test only. Production must not auto-repair.
            exported.repair();
            exported.migrate();

            try (Connection connection = dataSource.getConnection()) {
                assertTrue(FlywayTestSupport.versionApplied(connection, "3"));
                assertEquals(profilesBefore, FlywayTestSupport.countProfiles(connection));
                assertEquals(usersBefore, FlywayTestSupport.countUsers(connection));
                assertEquals(jsonBefore, FlywayTestSupport.singleProfileData(connection));
                assertEquals(ownerBefore, FlywayTestSupport.singleProfileOwnerId(connection));
                assertEquals(1, FlywayTestSupport.countOwnedByUserOne(connection));
            }
        }
    }

    private static PostgreSQLContainer<?> postgres17() {
        return new PostgreSQLContainer<>("postgres:17");
    }

    private static DataSource dataSource(PostgreSQLContainer<?> postgres) {
        return FlywayTestSupport.dataSource(
                postgres.getJdbcUrl(),
                postgres.getUsername(),
                postgres.getPassword()
        );
    }
}
