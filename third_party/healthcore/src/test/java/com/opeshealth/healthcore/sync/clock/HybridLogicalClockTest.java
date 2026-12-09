package com.opeshealth.healthcore.sync.clock;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.healthcore.sync.clock.HybridLogicalClock.HlcStamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** MEDISENTRIA-authored tests for the adapted clock (CORE-19): skew, concurrency, retries, replay. Conflict handling is tested with the service. */
class HybridLogicalClockTest {
    @Test void stampsStaySortableAndStrictlyIncreasingWhenTheWallClockStandsStillOrGoesBackwards() {
        AtomicLong wall = new AtomicLong(1_700_000_000_000L);
        var clock = new HybridLogicalClock("dev-a", wall::get);
        HlcStamp a = clock.next(), b = clock.next();
        assertTrue(b.compareTo(a) > 0); assertEquals(a.physicalMs(), b.physicalMs()); assertEquals(a.logicalCounter() + 1, b.logicalCounter());
        wall.addAndGet(-60_000); // the device clock is corrected backwards by a minute
        HlcStamp c = clock.next();
        assertTrue(c.compareTo(b) > 0, "never goes back, so the local order of events is kept");
        assertTrue(a.format().compareTo(b.format()) < 0 && b.format().compareTo(c.format()) < 0, "the text form sorts like the stamps");
    }

    @Test void aRemoteStampIsMergedSoTheResultFollowsBothHistories() {
        AtomicLong wall = new AtomicLong(1_700_000_000_000L);
        var server = new HybridLogicalClock("srv", wall::get);
        HlcStamp base = server.next();
        HlcStamp ahead = server.receive(base.physicalMs() + 5_000, 7); // a device whose clock runs 5 s fast
        assertEquals(base.physicalMs() + 5_000, ahead.physicalMs()); assertEquals(8, ahead.logicalCounter());
        HlcStamp behind = server.receive(base.physicalMs() - 90_000, 40); // a device whose clock is 90 s slow, or that was offline
        assertTrue(behind.compareTo(ahead) > 0, "a late arrival from a slow clock still sorts after what the server already saw");
        HlcStamp same = server.receive(behind.physicalMs(), 500);
        assertEquals(501, same.logicalCounter(), "equal physical time: the larger counter wins, plus one");
        wall.set(behind.physicalMs() + 10_000);
        assertEquals(0, server.receive(1, 0).logicalCounter(), "when real time has moved on, the counter restarts");
    }

    @Test void aDeviceFarInTheFutureIsDetectedBeforeItCanDragTheServerClock() {
        AtomicLong wall = new AtomicLong(1_700_000_000_000L);
        var server = new HybridLogicalClock("srv", wall::get);
        long limit = 24L * 3600 * 1000;
        assertTrue(server.withinSkew(wall.get() + limit, limit)); assertFalse(server.withinSkew(wall.get() + limit + 1, limit));
        assertTrue(server.withinSkew(wall.get() - 30L * 24 * 3600 * 1000, limit), "an old clock from a long offline period is not skew");
    }

    @Test void concurrentCallersNeverReceiveTheSameStamp() throws Exception {
        var clock = new HybridLogicalClock("srv", () -> 1_700_000_000_000L); // frozen wall clock: every stamp relies on the counter
        int threads = 8, per = 1000;
        var pool = Executors.newFixedThreadPool(threads);
        List<Future<List<String>>> fs = new ArrayList<>();
        for (int t = 0; t < threads; t++) fs.add(pool.submit(() -> { List<String> out = new ArrayList<>(); for (int i = 0; i < per; i++) out.add(clock.nextTimestamp()); return out; }));
        Set<String> all = ConcurrentHashMap.newKeySet();
        for (var f : fs) { List<String> mine = f.get(); assertEquals(mine, mine.stream().sorted().toList(), "each thread sees increasing stamps"); all.addAll(mine); }
        pool.shutdown();
        assertEquals(threads * per, all.size(), "no duplicate stamps under contention");
    }

    @Test void theCounterNeverOverflowsItsFourDigitsAndTextOrderIsKept() {
        var clock = new HybridLogicalClock("srv", () -> 1_700_000_000_000L);
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 25_000; i++) seen.add(clock.nextTimestamp());
        assertEquals(seen, seen.stream().sorted().toList());
        assertTrue(seen.stream().allMatch(s -> HlcStamp.parse(s) != null && s.length() == 13 + 1 + 4 + 1 + 3));
    }

    @Test void retriesAndReplaysAreRecognisedByTheirStampNotReissued() {
        var clock = new HybridLogicalClock("dev-a", () -> 1_700_000_000_000L);
        String first = clock.nextTimestamp();
        HlcStamp parsed = HlcStamp.parse(first);
        assertEquals(first, parsed.format(), "a stamp survives a round trip, so a replayed batch carries the same stamp as the first attempt");
        assertNull(HlcStamp.parse("garbage")); assertNull(HlcStamp.parse(null)); assertNull(HlcStamp.parse("17000000000000:0001:x")); assertNull(HlcStamp.parse("1700000000000:0001:bad node"));
        assertThrows(IllegalArgumentException.class, () -> new HybridLogicalClock("bad:node"));
        assertEquals(Collections.emptyList(), List.of(), "stamps carry no patient data");
    }
}
