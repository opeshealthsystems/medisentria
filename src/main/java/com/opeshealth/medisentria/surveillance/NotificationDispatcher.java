package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The background sender. It works for one organisation at a time, only those the operator named, each in its own organisation-bound transactions under the same row security as a person. Its
 * identity holds no right until an administrator grants it the notification_dispatcher role (and loses it when that is revoked); every attempt is in the organisation's audit trail under its name.
 */
@Component
class NotificationDispatcher {
    static final String ACTOR = "system:notification-dispatcher";
    private static final Duration PAUSE_WHEN_REFUSED = Duration.ofHours(1);
    private final NotificationDeliveryService delivery;
    private final NotificationDeliverySettings settings;
    private final Map<UUID, Instant> paused = new ConcurrentHashMap<>();
    NotificationDispatcher(NotificationDeliveryService delivery, NotificationDeliverySettings settings) { this.delivery = delivery; this.settings = settings; }

    @Scheduled(initialDelayString = "${app.notify.interval-seconds:60}", fixedDelayString = "${app.notify.interval-seconds:60}", timeUnit = java.util.concurrent.TimeUnit.SECONDS)
    void tick() { settings.organisations().forEach(this::sendFor); }

    void sendFor(UUID tenant) {
        if (paused.getOrDefault(tenant, Instant.MIN).isAfter(Instant.now())) return;
        // The organisation stands in for the facility: this identity belongs to none.
        Principal self = new Principal(new Scope(tenant, tenant, ACTOR), null, Instant.now(), null, Set.of(), null);
        try {
            if (delivery.anythingDue(self)) delivery.run(self, "NOTIFICATION_SEND", NotificationDeliveryService.DISPATCH, 50, Duration.ofMinutes(5));
        } catch (FoundationExceptions.Denied ex) { // one audited refusal an hour, not one a minute
            paused.put(tenant, Instant.now().plus(PAUSE_WHEN_REFUSED));
            LoggerFactory.getLogger(NotificationDispatcher.class).warn("Automatic sending of notifications is refused for organisation {} ({}); see docs/release/notification-delivery.md", tenant, ex.reason());
        } catch (RuntimeException ex) { LoggerFactory.getLogger(NotificationDispatcher.class).error("Automatic sending of notifications failed for organisation {}; it is tried again", tenant, ex); }
    }
}
