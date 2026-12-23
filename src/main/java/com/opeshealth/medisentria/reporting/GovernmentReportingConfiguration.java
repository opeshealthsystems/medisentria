package com.opeshealth.medisentria.reporting;

import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

/** The real connection exists only when the operator turns it on (docs/release/government-reporting-connection.md). Unusable values stop the application instead of falling back to the test receiver. */
@Configuration
class GovernmentReportingConfiguration {
    @Bean @ConditionalOnProperty(name = "app.dhis2.enabled", havingValue = "true")
    Dhis2GovernmentAdapter dhis2GovernmentAdapter(Environment env) { return new Dhis2GovernmentAdapter(settings(env::getProperty)); }

    static Dhis2GovernmentAdapter.Settings settings(java.util.function.Function<String, String> env) {
        String token = value(env, "token"), file = value(env, "token-file");
        if (!token.isEmpty() && !file.isEmpty()) throw new IllegalStateException("Give the DHIS2 token either directly or in a file, not both");
        if (!file.isEmpty()) try { token = Files.readString(Path.of(file)).trim(); } catch (IOException | RuntimeException e) { throw new IllegalStateException("The DHIS2 token file cannot be read"); }
        int seconds; UUID tenant;
        try { seconds = Integer.parseInt(value(env, "timeout-seconds").isEmpty() ? "30" : value(env, "timeout-seconds")); } catch (NumberFormatException e) { throw new IllegalStateException("The DHIS2 time limit must be a number of seconds"); }
        try { tenant = UUID.fromString(value(env, "tenant-id")); } catch (IllegalArgumentException e) { throw new IllegalStateException("The organisation allowed to use the DHIS2 connection must be named"); }
        return new Dhis2GovernmentAdapter.Settings(value(env, "base-url"), token, value(env, "data-set"), Duration.ofSeconds(seconds), tenant, value(env, "allow-private-address").equals("true"));
    }
    private static String value(java.util.function.Function<String, String> env, String key) { String v = env.apply("app.dhis2." + key); return v == null ? "" : v.trim(); }
}
