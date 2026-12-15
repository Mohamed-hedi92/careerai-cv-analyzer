package com.moham.cv_analyzer.db;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class V2MigrationSafetyTest {

    @Test
    void v2MustNotAssignExistingProfilesToUserOne() throws IOException {
        assertSafeOwnershipSql(
                "db/migration/V2__add_cv_profile_owner.sql",
                true
        );
    }

    @Test
    void v3MustNotAssignExistingProfilesToUserOne() throws IOException {
        assertSafeOwnershipSql(
                "db/migration/V3__ensure_cv_profiles_owner.sql",
                true
        );
    }

    @Test
    void v4OnlyReadsAndNeverChangesSchemaOrData() throws IOException {
        String sql = readMigration("db/migration/V4__verify_cv_profiles_schema.sql");
        String statements = sql
                .replaceAll("(?m)--.*$", "")
                .replaceAll("'[^']*'", "''");

        assertFalse(
                statements.matches("(?is).*\\b(insert|update|delete|alter|drop|truncate|create|grant|revoke)\\b.*"),
                "V4 must only read catalog tables and raise; it must not change schema or data");
        assertTrue(statements.contains("RAISE EXCEPTION"),
                "V4 must fail closed with RAISE EXCEPTION");
    }

    private static void assertSafeOwnershipSql(String classpathLocation, boolean mustCreateTable)
            throws IOException {
        String sql = readMigration(classpathLocation);
        String statements = sql.replaceAll("(?m)--.*$", "");

        assertFalse(statements.matches("(?is).*owner_id\\s*=\\s*1.*"),
                classpathLocation + " must not assign existing CV profiles to user ID 1");
        assertFalse(statements.toLowerCase().contains("update cv_profiles"),
                classpathLocation + " must not UPDATE cv_profiles to invent ownership");
        assertFalse(statements.toLowerCase().contains("delete from cv_profiles"),
                classpathLocation + " must not delete CV profiles");
        if (mustCreateTable) {
            assertTrue(statements.contains("CREATE TABLE cv_profiles"),
                    classpathLocation + " must create cv_profiles when missing");
        }
    }

    private static String readMigration(String classpathLocation) throws IOException {
        try (InputStream inputStream = Thread.currentThread()
                .getContextClassLoader()
                .getResourceAsStream(classpathLocation)) {
            assertNotNull(inputStream, "Missing " + classpathLocation);
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
