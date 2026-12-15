package com.moham.cv_analyzer.support;

import java.util.regex.Pattern;

/**
 * Refuses JDBC URLs that point at the local Docker Compose database.
 *
 * <p>Tests must only touch throwaway databases (Zonky embedded PostgreSQL on a
 * random port, or Testcontainers). The Compose database listens on the default
 * PostgreSQL port 5432 and is called {@code cv_analyzer}.
 */
public final class ComposeDatabaseGuard {

    /**
     * Local host on the default port, written with or without ":5432".
     * {@code jdbc:postgresql://localhost/x} also means port 5432.
     */
    private static final Pattern LOCAL_DEFAULT_PORT = Pattern.compile(
            "^jdbc:postgresql://(localhost|127\\.0\\.0\\.1|\\[::1]|host\\.docker\\.internal)(:5432)?([/?].*)?$",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern COMPOSE_DATABASE_NAME = Pattern.compile(
            "/cv_analyzer([?].*)?$",
            Pattern.CASE_INSENSITIVE
    );

    private ComposeDatabaseGuard() {
    }

    public static void assertNotComposeDatabase(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            return;
        }
        String url = jdbcUrl.trim();
        if (LOCAL_DEFAULT_PORT.matcher(url).matches()) {
            throw new IllegalStateException(
                    "Tests must not use the local default PostgreSQL port 5432 (Compose database): " + url);
        }
        if (COMPOSE_DATABASE_NAME.matcher(url).find()) {
            throw new IllegalStateException(
                    "Tests must not use the Compose database name cv_analyzer: " + url);
        }
    }
}
