package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.reporting.GovernmentReportingAdapter.*;
import com.opeshealth.medisentria.reporting.SyntheticDhis2.Mode;
import java.net.InetAddress;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** The DHIS2 connection against a synthetic server on this machine. It is not evidence of conformance with a real DHIS2. */
class Dhis2GovernmentAdapterTest {
    static final UUID TENANT = UUID.randomUUID();
    static final String A = "fbfJHSPpUQD", B = "cYeuwXTCPkU.pq2XI5kz2BY", ORG = "DiszpKrYNg8";
    final SyntheticDhis2 server = new SyntheticDhis2();
    final Dhis2GovernmentAdapter adapter = new Dhis2GovernmentAdapter(settings(server.url(), Duration.ofMillis(700), true), true);
    @AfterEach void stop() { server.close(); }

    static Dhis2GovernmentAdapter.Settings settings(String url, Duration timeout, boolean local) { return new Dhis2GovernmentAdapter.Settings(url, SyntheticDhis2.TOKEN, "pBOMPrpg1QX", timeout, TENANT, local); }
    static Submission report(String label) { return new Submission(Dhis2GovernmentAdapter.RECIPIENT, "2026-10", "orgunit:n", ORG, 1, Map.of(A, 12L, B, 0L), "report:1", label); }

    @Test void aTrialRunComesFirstAndTheImportIsReadBack() {
        assertEquals(Match.NONE, adapter.readBack(report(null)).match());
        for (boolean plain : new boolean[] { false, true }) {
            server.reset(Mode.OK); server.plain = plain;
            var r = adapter.submit(report("Partial report"));
            assertEquals(Outcome.SENT, r.outcome()); assertEquals(2, r.imported()); assertEquals(0, r.conflicts()); assertTrue(r.receiptRef().startsWith("sha256:"));
            assertEquals(List.of("POST importStrategy=CREATE_AND_UPDATE&dryRun=true", "POST importStrategy=CREATE_AND_UPDATE&dryRun=false"), server.requests);
            assertEquals("{\"dataSet\":\"pBOMPrpg1QX\",\"period\":\"202610\",\"orgUnit\":\"DiszpKrYNg8\",\"dataValues\":[{\"dataElement\":\"cYeuwXTCPkU\",\"categoryOptionCombo\":\"pq2XI5kz2BY\",\"value\":\"0\",\"comment\":\"Partial report\"},{\"dataElement\":\"fbfJHSPpUQD\",\"value\":\"12\",\"comment\":\"Partial report\"}]}", server.bodies.getLast());
            assertEquals(List.of("report:1:dry", "report:1"), server.keys);
            assertEquals(Match.SAME, adapter.readBack(report(null)).match());
        }
        // Replay: DHIS2 leaves unchanged values alone and says so; the read shows they are there.
        var again = adapter.submit(report("Partial report"));
        assertEquals(Outcome.SENT, again.outcome()); assertEquals(2, again.ignored()); assertEquals(2, server.held.size());
        server.held.replaceAll((k, v) -> k.contains(A) ? "13" : v);
        var changed = adapter.readBack(report(null)); assertEquals(Match.DIFFERENT, changed.match()); assertEquals(List.of(A + " differs at the receiver"), changed.notes());
        server.mode = Mode.DOWN_FOR_READING; assertEquals(Match.UNAVAILABLE, adapter.readBack(report(null)).match());
    }

    @Test void conflictsAreShownAndARefusedTrialSendsNothing() {
        server.mode = Mode.CONFLICT_DRY;
        var r = adapter.submit(report(null));
        assertEquals(Outcome.REFUSED, r.outcome()); assertEquals(1, server.requests.size()); assertTrue(server.held.isEmpty()); assertEquals(1, r.conflicts());
        assertTrue(r.notes().contains("Data element not in data set (fbfJHSPpUQD)"), r.notes().toString());
        server.reset(Mode.CONFLICT_IMPORT);
        r = adapter.submit(report(null));
        assertEquals(Outcome.SENT, r.outcome(), "part of it was stored, so it is not 'not sent'"); assertEquals(409, r.httpStatus()); assertEquals(1, r.imported()); assertEquals(1, r.ignored()); assertEquals(1, r.conflicts());
        assertEquals(Match.DIFFERENT, adapter.readBack(report(null)).match());
    }

    @Test void refusalsAndRedirectsAreNotSentAndTheTokenIsNeverShown() {
        for (Mode m : List.of(Mode.REFUSE_TOKEN, Mode.REDIRECT)) {
            server.reset(m); var r = adapter.submit(report(null));
            assertEquals(Outcome.REFUSED, r.outcome()); assertEquals(1, server.requests.size()); assertNull(r.receiptRef()); assertFalse(r.toString().contains(SyntheticDhis2.TOKEN));
            assertEquals(Match.UNAVAILABLE, adapter.readBack(report(null)).match());
        }
        assertFalse(settings("https://x.example", Duration.ofSeconds(1), false).toString().contains(SyntheticDhis2.TOKEN));
        server.close();
        var down = adapter.submit(report(null)); assertEquals(Outcome.REFUSED, down.outcome()); assertEquals(0, down.httpStatus());
    }

    @Test void noClearAnswerIsUnknownNeverSentOrRefused() {
        for (Mode m : List.of(Mode.HANG_BEFORE_STORING, Mode.HANG_AFTER_STORING, Mode.MALFORMED, Mode.ASYNC, Mode.ERROR_500, Mode.HUGE)) {
            server.reset(m); var r = adapter.submit(report(null));
            assertEquals(Outcome.UNKNOWN, r.outcome(), m.name()); assertNull(r.receiptRef(), m.name()); assertNull(r.imported(), m.name());
            assertEquals(m == Mode.HANG_AFTER_STORING || m == Mode.MALFORMED ? Match.SAME : Match.NONE, adapter.readBack(report(null)).match(), m.name());
        }
    }

    @Test void onlyPlainHttpsPublicAddressesAndCompleteSettingsAreAccepted(@TempDir Path dir) throws Exception {
        for (String bad : List.of("http://dhis2.example", "https://user:pw@dhis2.example", "https://dhis2.example/?a=1", "ftp://dhis2.example", "", "https:///x"))
            assertThrows(IllegalStateException.class, () -> new Dhis2GovernmentAdapter(settings(bad, Duration.ofSeconds(1), false)), bad);
        assertThrows(IllegalStateException.class, () -> new Dhis2GovernmentAdapter(settings(server.url(), Duration.ofSeconds(1), true)), "plain http is impossible outside this test");
        for (String inside : List.of("https://127.0.0.1", "https://10.1.2.3", "https://169.254.169.254", "https://[::1]", "https://100.64.0.1"))
            assertTrue(new Dhis2GovernmentAdapter(settings(inside, Duration.ofSeconds(1), false)).submit(report(null)).notes().getFirst().contains("private network address"), inside);
        assertFalse(com.opeshealth.medisentria.foundation.OutboundAddress.isPublic("fd00::1")); assertTrue(com.opeshealth.medisentria.foundation.OutboundAddress.isPublic("8.8.8.8"));
        assertTrue(adapter.recipients(UUID.randomUUID()).isEmpty(), "one organisation only");
        assertTrue(adapter.validElement(A) && adapter.validElement(B)); assertFalse(adapter.validElement("DE_1") || adapter.validOrgUnit("orgunit:n"));
        Path file = Files.writeString(dir.resolve("token"), SyntheticDhis2.TOKEN + "\n");
        Map<String, String> env = new HashMap<>(Map.of("app.dhis2.base-url", "https://dhis2.example/dhis/", "app.dhis2.token-file", file.toString(), "app.dhis2.data-set", "pBOMPrpg1QX", "app.dhis2.tenant-id", TENANT.toString()));
        var s = GovernmentReportingConfiguration.settings(env::get); new Dhis2GovernmentAdapter(s);
        assertEquals(SyntheticDhis2.TOKEN, s.token()); assertEquals(Duration.ofSeconds(30), s.timeout()); assertFalse(s.allowPrivateAddress());
        env.put("app.dhis2.token", "another-token-value"); assertThrows(IllegalStateException.class, () -> GovernmentReportingConfiguration.settings(env::get));
        env.remove("app.dhis2.token"); env.put("app.dhis2.tenant-id", ""); assertThrows(IllegalStateException.class, () -> GovernmentReportingConfiguration.settings(env::get));
    }
}
