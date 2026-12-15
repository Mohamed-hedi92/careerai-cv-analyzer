package com.moham.cv_analyzer.db;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class FlywayMigrationTest {

    @Test
    void freshDatabaseCreatesUsersAndOwnedProfiles() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {

                assertTrue(FlywayTestSupport.tableExists(connection, "app_users"));
                assertTrue(FlywayTestSupport.tableExists(connection, "cv_profiles"));
                assertTrue(FlywayTestSupport.constraintExists(connection, "uk_app_users_email"));
                assertTrue(FlywayTestSupport.constraintExists(connection, "fk_cv_profiles_owner"));
                assertTrue(FlywayTestSupport.indexExists(connection, "idx_cv_profiles_owner_id"));
                assertFalse(FlywayTestSupport.isOwnerIdNullable(connection));
                assertEquals(3, appliedVersions(connection));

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
    void existingUnownedProfilesArePreservedAndNotAssignedToUserOne() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedLegacyUnownedSchema(dataSource);
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement();
                 ResultSet profiles = statement.executeQuery(
                         "SELECT id, owner_id, profile_data FROM cv_profiles")) {

                assertTrue(profiles.next());
                assertEquals("{\"fullName\":\"Unowned\"}", profiles.getString("profile_data"));
                assertEquals(0, profiles.getInt("owner_id"));
                assertTrue(profiles.wasNull());
                assertFalse(profiles.next());

                assertTrue(FlywayTestSupport.isOwnerIdNullable(connection));
                assertTrue(FlywayTestSupport.constraintExists(connection, "fk_cv_profiles_owner"));
                assertTrue(FlywayTestSupport.indexExists(connection, "idx_cv_profiles_owner_id"));
                assertEquals(0, FlywayTestSupport.countOwnedByUserOne(connection));
            }
        }
    }

    @Test
    void completeExistingSchemaCanBeBaselinedWithoutChangingData() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedCompleteOwnedSchema(dataSource);
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement();
                 ResultSet profiles = statement.executeQuery(
                         "SELECT owner_id, profile_data FROM cv_profiles")) {
                assertTrue(profiles.next());
                assertEquals(1, profiles.getLong("owner_id"));
                assertEquals("{\"reviewStatus\":\"CONFIRMED\"}", profiles.getString("profile_data"));
                assertFalse(profiles.next());
            }
        }
    }

    @Test
    void validateFailsOnOldV2ChecksumAndDoesNotRepair() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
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
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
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
                assertEquals(1, FlywayTestSupport.countOwnedByUserOne(connection));
            }

            Flyway exported = FlywayTestSupport.flyway(dataSource);
            assertThrows(FlywayValidateException.class, exported::validate);
            assertThrows(FlywayValidateException.class, exported::migrate);

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.versionApplied(connection, "3"));
                assertEquals(originalChecksum, FlywayTestSupport.checksumForVersion(connection, "2"));
                assertEquals(1, FlywayTestSupport.countProfiles(connection));
                assertEquals(1, FlywayTestSupport.countUsers(connection));
                assertEquals("{\"fullName\":\"Unowned\"}", FlywayTestSupport.singleProfileData(connection));
                assertEquals(1L, FlywayTestSupport.singleProfileOwnerId(connection));
            }
        }
    }

    @Test
    void testOnlyRepairThenExportedV3AppliesWithoutChangingReplayedData() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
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

    @Test
    void migrateIsIdempotentWhenInvokedTwice() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.flyway(dataSource).migrate();
            int afterFirst;
            try (Connection connection = dataSource.getConnection()) {
                afterFirst = FlywayTestSupport.countProfiles(connection);
                assertEquals(3, appliedVersions(connection));
            }

            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection()) {
                assertEquals(afterFirst, FlywayTestSupport.countProfiles(connection));
                assertEquals(3, appliedVersions(connection));
            }
        }
    }

    @Test
    void productionConfigRefusesToBaselineAnExistingSchemaAutomatically() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedLegacyUnownedSchema(dataSource);

            assertThrows(FlywayException.class,
                    () -> FlywayTestSupport.flywayLikeProduction(dataSource).migrate());

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.tableExists(connection, "flyway_schema_history"));
                assertFalse(FlywayTestSupport.columnExists(connection, "cv_profiles", "owner_id"));
                assertEquals(1, FlywayTestSupport.countProfiles(connection));
                assertEquals(1, FlywayTestSupport.countUsers(connection));
            }
        }
    }

    @Test
    void danglingOwnerReferencesFailClosedWithoutChangingData() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedLegacySchemaWithDanglingOwner(dataSource);

            assertThrows(FlywayException.class,
                    () -> FlywayTestSupport.flyway(dataSource).migrate());

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.versionApplied(connection, "2"));
                assertFalse(FlywayTestSupport.constraintExists(connection, "fk_cv_profiles_owner"));
                assertEquals(3, FlywayTestSupport.countProfiles(connection));
                assertEquals(1, FlywayTestSupport.countUsers(connection));
                assertEquals(1, FlywayTestSupport.countProfilesWithOwner(connection, 1));
                assertEquals(1, FlywayTestSupport.countProfilesWithOwner(connection, 999));
                assertEquals(1, FlywayTestSupport.countUnownedProfiles(connection));
            }
        }
    }

    @Test
    void schemaFromBeforeAuthenticationFailsClosedWithoutChangingData() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedProfilesWithoutUsersTable(dataSource);

            // Baseline marks V1 as applied, so app_users is never created and
            // the V2 foreign key cannot be added.
            assertThrows(FlywayException.class,
                    () -> FlywayTestSupport.flyway(dataSource).migrate());

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.versionApplied(connection, "2"));
                assertFalse(FlywayTestSupport.tableExists(connection, "app_users"));
                assertFalse(FlywayTestSupport.columnExists(connection, "cv_profiles", "owner_id"));
                assertEquals(1, FlywayTestSupport.countProfiles(connection));
            }
        }
    }

    @Test
    void notValidForeignKeyIsRejectedByVerificationWithoutChangingData() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedOwnedSchemaWithNotValidForeignKey(dataSource);

            assertThrows(FlywayException.class,
                    () -> FlywayTestSupport.flyway(dataSource).migrate());

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.versionApplied(connection, "4"));
                assertEquals(2, FlywayTestSupport.countProfiles(connection));
                assertEquals(1, FlywayTestSupport.countProfilesWithOwner(connection, 1));
                assertEquals(1, FlywayTestSupport.countProfilesWithOwner(connection, 999));
            }
        }
    }

    @Test
    void foreignKeyToAnotherTableIsRejectedByVerificationWithoutChangingData() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.seedOwnedSchemaWithForeignKeyToOtherTable(dataSource);

            assertThrows(FlywayException.class,
                    () -> FlywayTestSupport.flyway(dataSource).migrate());

            try (Connection connection = dataSource.getConnection()) {
                assertFalse(FlywayTestSupport.versionApplied(connection, "4"));
                assertFalse(FlywayTestSupport.constraintExists(connection, "fk_cv_profiles_owner"));
                assertEquals(1, FlywayTestSupport.countProfiles(connection));
                assertEquals(1, FlywayTestSupport.countProfilesWithOwner(connection, 42));
            }
        }
    }

    @Test
    void freshDatabaseAppliesVerificationMigration() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start()) {
            DataSource dataSource = postgres.getPostgresDatabase();
            FlywayTestSupport.flyway(dataSource).migrate();

            try (Connection connection = dataSource.getConnection()) {
                assertTrue(FlywayTestSupport.versionApplied(connection, "4"));
            }
        }
    }

    private static int appliedVersions(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("""
                     SELECT COUNT(*)
                     FROM flyway_schema_history
                     WHERE success = TRUE
                       AND version IN ('1', '2', '3')
                     """)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }
}
