package com.opeshealth.medisentria.myhealth;

import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;

/** What the operator decides about text messages to citizens (docs/release/text-messages.md). Read at start-up; an unusable value stops the application. */
@Configuration
class TextMessageSettings {
    private static final Duration LONGEST_WAIT = Duration.ofHours(6);
    private final Set<UUID> organisations = new LinkedHashSet<>();
    private final List<String> prefixes;
    private final int timeoutSeconds, maxAttempts, firstRetrySeconds;

    TextMessageSettings(@Value("${app.sms.mode:off}") String mode, @Value("${app.sms.organisations:}") String organisations, @Value("${app.sms.number-prefixes:}") String prefixes, @Value("${app.sms.timeout-seconds:10}") String timeout,
            @Value("${app.sms.max-attempts:5}") String attempts, @Value("${app.sms.first-retry-seconds:60}") String retry, @Value("${app.sms.interval-seconds:300}") String interval) {
        for (String s : organisations.split(",")) if (!s.isBlank()) {
            try { this.organisations.add(UUID.fromString(s.trim())); } catch (IllegalArgumentException ex) { throw new IllegalStateException("MEDISENTRIA_SMS_ORGANISATIONS must be organisation identifiers separated by commas"); }
        }
        this.prefixes = Arrays.stream(prefixes.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        if (this.prefixes.stream().anyMatch(x -> !x.matches("\\+[1-9][0-9]{0,6}"))) throw new IllegalStateException("MEDISENTRIA_SMS_NUMBER_PREFIXES must be country codes such as +237, separated by commas");
        if (mode.equals("https") && this.prefixes.isEmpty()) throw new IllegalStateException("MEDISENTRIA_SMS_NUMBER_PREFIXES must name the country codes that may be used, so that nobody can make this system send costly messages abroad");
        timeoutSeconds = within("MEDISENTRIA_SMS_TIMEOUT_SECONDS", timeout, 1, 30); maxAttempts = within("MEDISENTRIA_SMS_MAX_ATTEMPTS", attempts, 1, 10); firstRetrySeconds = within("MEDISENTRIA_SMS_FIRST_RETRY_SECONDS", retry, 1, 3600);
        within("MEDISENTRIA_SMS_INTERVAL_SECONDS", interval, 10, 3600);
    }
    private static int within(String name, String value, int floor, int ceiling) {
        try { int n = Integer.parseInt(value.trim()); if (n >= floor && n <= ceiling) return n; } catch (NumberFormatException ignored) { /* reported below */ }
        throw new IllegalStateException(name + " must be a whole number from " + floor + " to " + ceiling);
    }

    /** One provider account serves the installation, so the operator names the organisations that may use it. */
    Set<UUID> organisations() { return Collections.unmodifiableSet(organisations); }
    List<String> prefixes() { return prefixes; }
    int maxAttempts() { return maxAttempts; }
    /** How long an attempt may stay unanswered (a crash, for instance) before it is tried again. */
    Duration lease() { return Duration.ofSeconds(timeoutSeconds + 30L); }
    /** Each wait is four times the last, never more than six hours. */
    Duration backoff(int failures) {
        Duration d = Duration.ofSeconds(firstRetrySeconds);
        for (int i = 1; i < failures && d.compareTo(LONGEST_WAIT) < 0; i++) d = d.multipliedBy(4);
        return d.compareTo(LONGEST_WAIT) > 0 ? LONGEST_WAIT : d;
    }

    @Bean TextSender textSender(@Value("${app.sms.mode:off}") String mode, @Value("${app.sms.url:}") String url, @Value("${app.sms.method:POST}") String method, @Value("${app.sms.header-name:}") String header, @Value("${app.sms.header-secret-file:}") String secret,
            @Value("${app.sms.body-format:json}") String format, @Value("${app.sms.body:}") String body, @Value("${app.sms.success-status:200,201,202}") String success, @Value("${app.sms.message-id-pointer:}") String pointer, @Value("${app.sms.sender:}") String sender,
            @Value("${app.sms.allow-private-network:false}") boolean allowPrivate, @Value("${app.sms.allow-loopback-http:false}") boolean loopback) {
        return switch (mode) {
            case "off" -> new TextSender.Off();
            case "https" -> new HttpsTextSender(new HttpsTextSender.Provider(url, method, header, secret, format, body, success, pointer, sender), organisations, Duration.ofSeconds(timeoutSeconds), allowPrivate, loopback);
            default -> throw new IllegalStateException("MEDISENTRIA_SMS_MODE must be off or https");
        };
    }
    /** The background sender runs only where a provider is configured. */
    @Configuration @EnableScheduling @ConditionalOnProperty(name = "app.sms.mode", havingValue = "https")
    static class Background {}
}
