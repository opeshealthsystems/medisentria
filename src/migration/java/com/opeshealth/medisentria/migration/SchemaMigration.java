package com.opeshealth.medisentria.migration;

import org.flywaydb.core.Flyway;

/** Separate, non-web migration entry point. Never part of the application artifact. */
public final class SchemaMigration {
    private SchemaMigration() {}
    public static void main(String[] args) {
        String url = required("APP_DB_URL");
        String user = required("APP_MIGRATION_DB_USER");
        String password = required("APP_MIGRATION_DB_PASSWORD");
        if (!url.startsWith("jdbc:postgresql:") || "medisentria_runtime".equals(user)) {
            throw new IllegalArgumentException("Dedicated PostgreSQL migration account required");
        }
        Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .validateOnMigrate(true)
                .load()
                .migrate();
    }
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing required environment variable: " + name);
        return value;
    }
}
