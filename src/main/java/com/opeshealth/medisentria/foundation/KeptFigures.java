package com.opeshealth.medisentria.foundation;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Totals over whole registers may be kept for a while instead of being counted again for every visitor (MEDISENTRIA_FIGURES_KEEP_SECONDS; 0, the default, always counts).
 * Only totals on screens go through here: snapshots, exports and official reports always count. The caller checks the user's rights before asking, and puts everything the total depends on
 * (places, period) in the key; organisations never share a total.
 */
@Component
public final class KeptFigures {
    /** A total and the moment it was counted. */
    public record Kept<T>(T value, Instant at) {}
    private static final class Slot { Kept<?> kept; }
    static final int MOST_SECONDS = 86_400, MOST_TOTALS = 1_000;
    private static final Map<String, Slot> SLOTS = new ConcurrentHashMap<>();
    private static volatile Duration keep = Duration.ZERO;

    public KeptFigures(@Value("${app.figures.keep-seconds:0}") String seconds) { use(seconds); }

    static void use(String seconds) {
        int s;
        try { s = Integer.parseInt(seconds.trim()); } catch (NumberFormatException e) { s = -1; }
        if (s < 0 || s > MOST_SECONDS) throw new IllegalStateException("MEDISENTRIA_FIGURES_KEEP_SECONDS must be a whole number from 0 to " + MOST_SECONDS);
        keep = Duration.ofSeconds(s); SLOTS.clear();
    }

    public static <T> T read(Principal p, String key, Supplier<T> count) { return at(p, key, count).value(); }

    @SuppressWarnings("unchecked")
    public static <T> Kept<T> at(Principal p, String key, Supplier<T> count) {
        Duration k = keep;
        if (k.isZero()) return new Kept<>(count.get(), Instant.now());
        if (SLOTS.size() > MOST_TOTALS) SLOTS.clear();
        Slot slot = SLOTS.computeIfAbsent(p.scope().tenantId() + "|" + key, x -> new Slot());
        // One visitor counts; others asking for the same total meanwhile wait for that result.
        synchronized (slot) {
            if (slot.kept == null || slot.kept.at().plus(k).isBefore(Instant.now())) { Instant now = Instant.now(); slot.kept = new Kept<>(count.get(), now); }
            return (Kept<T>) slot.kept;
        }
    }
}
