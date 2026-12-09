/*
 * =============================================================================
 * Opes HealthCore SDK — Hybrid Logical Clock (HLC)
 * Author / Architect : Jude Nshome — Opes Health Systems
 * Email              : nshome@opesware.com
 * Website            : https://www.opeshealthsystems.com
 * Location           : Douala, Cameroon
 * =============================================================================
 * ADAPTED for MEDISENTRIA CORE-19 (see third_party/healthcore/PROVENANCE.md): the unrelated in-memory QR health-card signer was removed,
 * the wall clock is injectable so clock skew can be tested, the logical counter cannot overflow its four digits, node ids are validated,
 * and stamps can be parsed and compared. The advance and merge rules are unchanged.
 */
package com.opeshealth.healthcore.sync.clock;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * A thread-safe hybrid logical clock producing lexicographically sortable {@code "<13-digit-epoch-ms>:<4-digit-counter>:<nodeId>"} stamps.
 * A stamp orders events that causally follow one another even when device wall clocks drift. It does NOT decide which of two concurrent
 * edits is right: callers must detect concurrency by version and resolve it by rule or review, never by "latest stamp wins".
 */
public final class HybridLogicalClock {
    public static final int MAX_COUNTER = 9999;
    private static final Pattern NODE = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern STAMP = Pattern.compile("(\\d{13}):(\\d{4}):([A-Za-z0-9_.-]{1,64})");

    public record HlcStamp(long physicalMs, int logicalCounter, String nodeId) implements Comparable<HlcStamp> {
        public String format() { return String.format("%013d:%04d:%s", physicalMs, logicalCounter, nodeId); }
        /** Parses a formatted stamp; returns null when the text is not a well-formed stamp. */
        public static HlcStamp parse(String text) {
            if (text == null) return null;
            var m = STAMP.matcher(text);
            return m.matches() ? new HlcStamp(Long.parseLong(m.group(1)), Integer.parseInt(m.group(2)), m.group(3)) : null;
        }
        @Override public int compareTo(HlcStamp o) {
            int c = Long.compare(physicalMs, o.physicalMs); if (c != 0) return c;
            c = Integer.compare(logicalCounter, o.logicalCounter); return c != 0 ? c : nodeId.compareTo(o.nodeId);
        }
    }

    private final String nodeId;
    private final LongSupplier wallClock;
    private final AtomicReference<HlcStamp> state;

    public HybridLogicalClock(String nodeId) { this(nodeId, System::currentTimeMillis); }

    public HybridLogicalClock(String nodeId, LongSupplier wallClock) {
        if (nodeId == null || !NODE.matcher(nodeId).matches()) throw new IllegalArgumentException("Invalid node id");
        this.nodeId = nodeId; this.wallClock = wallClock;
        this.state = new AtomicReference<>(new HlcStamp(wallClock.getAsLong(), 0, nodeId));
    }

    private HlcStamp bump(long physical, int counter) {
        return counter > MAX_COUNTER ? new HlcStamp(physical + 1, 0, nodeId) : new HlcStamp(physical, counter, nodeId);
    }

    /** Advances the local clock for a new local event. Always strictly greater than the previous stamp, even if the wall clock goes backwards. */
    public HlcStamp next() {
        return state.updateAndGet(prev -> {
            long wall = wallClock.getAsLong();
            return wall > prev.physicalMs() ? new HlcStamp(wall, 0, nodeId) : bump(prev.physicalMs(), prev.logicalCounter() + 1);
        });
    }

    /** Merges a remote stamp so the result is greater than both the local state and the remote stamp. */
    public HlcStamp receive(long remotePhysicalMs, int remoteCounter) {
        return state.updateAndGet(prev -> {
            long wall = wallClock.getAsLong();
            long max = Math.max(wall, Math.max(prev.physicalMs(), remotePhysicalMs));
            int counter;
            if (max == prev.physicalMs() && max == remotePhysicalMs) counter = Math.max(prev.logicalCounter(), remoteCounter) + 1;
            else if (max == prev.physicalMs()) counter = prev.logicalCounter() + 1;
            else if (max == remotePhysicalMs) counter = remoteCounter + 1;
            else counter = 0;
            return bump(max, counter);
        });
    }

    public String nextTimestamp() { return next().format(); }
    public String receiveRemote(long remotePhysicalMs, int remoteCounter) { return receive(remotePhysicalMs, remoteCounter).format(); }
    public HlcStamp current() { return state.get(); }

    /** A remote stamp this far ahead of the local wall clock is refused by callers: merging it would drag the whole clock into the future. */
    public boolean withinSkew(long remotePhysicalMs, long maxSkewMs) { return remotePhysicalMs - wallClock.getAsLong() <= maxSkewMs; }
}
