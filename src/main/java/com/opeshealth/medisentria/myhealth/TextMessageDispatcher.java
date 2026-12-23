package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Once a day it looks for reminders that are due; every few minutes it sends what waits. One organisation at a time, only those the operator named, under the same row security as a person. */
@Component
@ConditionalOnProperty(name = "app.sms.mode", havingValue = "https")
class TextMessageDispatcher {
    private static final int BATCH = 200;
    private final TextMessageService texts;
    private final TextMessageSettings settings;
    /** Where today's round through the people stands: the last account seen, or null when it is finished. A restart begins again; nobody is written to twice. */
    private record Round(LocalDate day, UUID after) {}
    private final Map<UUID, Round> rounds = new ConcurrentHashMap<>();
    private final Map<UUID, Instant> paused = new ConcurrentHashMap<>();
    TextMessageDispatcher(TextMessageService texts, TextMessageSettings settings) { this.texts = texts; this.settings = settings; }

    @Scheduled(initialDelayString = "${app.sms.interval-seconds:300}", fixedDelayString = "${app.sms.interval-seconds:300}", timeUnit = java.util.concurrent.TimeUnit.SECONDS)
    void tick() { settings.organisations().forEach(this::workFor); }

    private void workFor(UUID tenant) {
        if (paused.getOrDefault(tenant, Instant.MIN).isAfter(Instant.now())) return;
        Principal self = self(tenant);
        try {
            if (texts.quiet(self, Instant.now())) return;
            LocalDate today = LocalDate.now(TextMessageService.zone());
            Round r = rounds.get(tenant);
            if (r == null || !r.day().equals(today)) r = new Round(today, new UUID(0, 0));
            if (r.after() != null) rounds.put(tenant, new Round(today, texts.plan(self, r.after(), BATCH)));
            texts.sendWaiting(self, BATCH);
        } catch (FoundationExceptions.Denied ex) { // a suspended organisation or sender: one audited refusal an hour, not one every few minutes
            paused.put(tenant, Instant.now().plus(Duration.ofHours(1)));
        } catch (RuntimeException ex) { LoggerFactory.getLogger(TextMessageDispatcher.class).error("Sending text messages failed for organisation {}; it is tried again", tenant, ex); }
    }
    /** The organisation stands in for the facility: this identity belongs to none. An administrator can stop it at once by suspending its account. */
    static Principal self(UUID tenant) { return new Principal(new Scope(tenant, tenant, "system:reminder-sender"), null, Instant.now(), null, Set.of(), null); }
}
