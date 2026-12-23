package com.opeshealth.medisentria.surveillance;

import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** What the operator decides about sending disease notifications (docs/release/notification-delivery.md). Read at start-up; an unusable value stops the application. */
@Component
public class NotificationDeliverySettings {
    private static final Duration LONGEST_WAIT = Duration.ofHours(6);
    private final Set<UUID> organisations;
    private final int maxAttempts, firstRetrySeconds, heldCheckMinutes, timeoutSeconds;

    NotificationDeliverySettings(@Value("${app.notify.organisations:}") String organisations, @Value("${app.notify.max-attempts:8}") String maxAttempts,
            @Value("${app.notify.first-retry-seconds:60}") String firstRetry, @Value("${app.notify.held-check-minutes:60}") String heldCheck, @Value("${app.notify.timeout-seconds:10}") String timeout,
            @Value("${app.notify.interval-seconds:60}") String interval) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (String s : organisations.split(",")) if (!s.isBlank()) {
            try { ids.add(UUID.fromString(s.trim())); } catch (IllegalArgumentException ex) { throw new IllegalStateException("MEDISENTRIA_NOTIFY_ORGANISATIONS must be organisation identifiers separated by commas"); }
        }
        this.organisations = Collections.unmodifiableSet(ids);
        this.maxAttempts = within("MEDISENTRIA_NOTIFY_MAX_ATTEMPTS", maxAttempts, 1, 20);
        this.firstRetrySeconds = within("MEDISENTRIA_NOTIFY_FIRST_RETRY_SECONDS", firstRetry, 1, 3600);
        this.heldCheckMinutes = within("MEDISENTRIA_NOTIFY_HELD_CHECK_MINUTES", heldCheck, 1, 1440);
        this.timeoutSeconds = within("MEDISENTRIA_NOTIFY_TIMEOUT_SECONDS", timeout, 1, 30);
        within("MEDISENTRIA_NOTIFY_INTERVAL_SECONDS", interval, 10, 3600);
    }
    private static int within(String name, String value, int floor, int ceiling) {
        try { int n = Integer.parseInt(value.trim()); if (n >= floor && n <= ceiling) return n; } catch (NumberFormatException ignored) { /* reported below */ }
        throw new IllegalStateException(name + " must be a whole number from " + floor + " to " + ceiling);
    }

    /** One endpoint and one credential serve the installation, so the operator names the organisations that may use them. */
    public Set<UUID> organisations() { return organisations; }
    public int maxAttempts() { return maxAttempts; }
    public Duration timeout() { return Duration.ofSeconds(timeoutSeconds); }
    /** How long an attempt may stay unanswered (a crash, for instance) before it is tried again. */
    Duration lease() { return timeout().plusSeconds(30); }
    Duration heldCheck() { return Duration.ofMinutes(heldCheckMinutes); }
    /** Each wait is four times the last, never more than six hours. */
    Duration backoff(int failures) {
        Duration d = Duration.ofSeconds(firstRetrySeconds);
        for (int i = 1; i < failures && d.compareTo(LONGEST_WAIT) < 0; i++) d = d.multipliedBy(4);
        return d.compareTo(LONGEST_WAIT) > 0 ? LONGEST_WAIT : d;
    }
}
