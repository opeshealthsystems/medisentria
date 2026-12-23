package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.GovernmentReportingService.*;
import com.opeshealth.medisentria.reporting.SyntheticDhis2.Mode;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The whole report workflow over the DHIS2 connection, against a synthetic server on this machine. */
@Import(Dhis2ReportingIntegrationTest.Connected.class)
class Dhis2ReportingIntegrationTest extends FoundationTestBase {
    static final UUID TENANT = UUID.randomUUID();
    static final SyntheticDhis2 SERVER = new SyntheticDhis2();
    static final List<Boolean> IN_TRANSACTION = Collections.synchronizedList(new ArrayList<>());

    @TestConfiguration static class Connected {
        /** The real connection, watched for calls made while a database transaction is open. */
        @Bean GovernmentReportingAdapter connected() {
            var real = new Dhis2GovernmentAdapter(new Dhis2GovernmentAdapter.Settings(SERVER.url(), SyntheticDhis2.TOKEN, "pBOMPrpg1QX", Duration.ofMillis(700), TENANT, true), true);
            return new GovernmentReportingAdapter() {
                private void watch() { IN_TRANSACTION.add(TransactionSynchronizationManager.isActualTransactionActive()); }
                @Override public boolean supports(String r) { return real.supports(r); }
                @Override public Response submit(Submission s) { watch(); return real.submit(s); }
                @Override public ReadBack readBack(Submission s) { watch(); return real.readBack(s); }
                @Override public List<String> recipients(UUID t) { return real.recipients(t); }
                @Override public boolean test() { return real.test(); }
                @Override public boolean validElement(String r) { return real.validElement(r); }
                @Override public boolean validOrgUnit(String r) { return real.validOrgUnit(r); }
                @Override public boolean requiresOrgUnitMap() { return real.requiresOrgUnitMap(); }
            };
        }
    }

    @Autowired GovernmentReportingService svc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @AfterAll static void stop() { SERVER.close(); }

    private static final String TO = Dhis2GovernmentAdapter.RECIPIENT;
    private final String admin = subject("adm"), reviewer = subject("rev"), officer = subject("off");
    private Principal as(String who) { return principal(TENANT, who); }

    @BeforeEach void people() {
        grant(TENANT, admin, "integration_admin", "government_reporting"); grant(TENANT, reviewer, "report_reviewer", "government_reporting"); grant(TENANT, officer, "reporting_officer", "government_reporting");
        IN_TRANSACTION.clear();
    }
    private ReportView approved(UUID mapping, String period) {
        UUID id = UUID.randomUUID();
        svc.prepare(as(officer), id, mapping, period, "orgunit:national", Instant.now().plusSeconds(86400)); svc.validate(as(officer), id);
        svc.decide(as(officer), id, UUID.randomUUID(), "ZERO_ATTESTATION", "ATTESTED", "check:z"); svc.decide(as(reviewer), id, UUID.randomUUID(), "ROSTER", "SEND_PARTIAL", "law:x");
        return svc.approve(as(reviewer), id);
    }
    private ReportView send(ReportView r) { return svc.send(as(officer), r.reportId(), UUID.randomUUID()); }

    @Test void theWholeWorkflowOverTheConnection() {
        String a = subject("ga"), b = subject("gb");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme")) grant(TENANT, s, "government_reviewer", purpose);
        UUID pol = UUID.randomUUID(), def = UUID.randomUUID();
        surveillance.proposePolicy(as(a), new SurveillanceService.PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(as(b), pol, "APPROVE", "approval:x");
        malaria.proposeDefinition(as(a), def, pol); malaria.decideDefinition(as(b), def, "APPROVE", "approval:y");

        assertEquals(new RouteView(TO, false, true), svc.routes(as(officer)).getFirst());
        UUID stranger = UUID.randomUUID(); String sa = subject("adm"); grant(stranger, sa, "integration_admin", "government_reporting");
        List<Element> els = List.of(new Element("MALARIA_CONFIRMED_CASES", "fbfJHSPpUQD"), new Element("MALARIA_DEATHS", "cYeuwXTCPkU.pq2XI5kz2BY"));
        assertTrue(svc.routes(principal(stranger, sa)).stream().allMatch(RouteView::test));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeMapping(principal(stranger, sa), new MappingCommand(UUID.randomUUID(), "x", TO, els)), "the national credential serves one organisation");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeMapping(as(admin), new MappingCommand(UUID.randomUUID(), "bad", TO, List.of(new Element("MALARIA_DEATHS", "DE_1")))));
        assertEquals(1, denials(TENANT, "INVALID_RECEIVER_CODE"));
        UUID m = UUID.randomUUID(); svc.proposeMapping(as(admin), new MappingCommand(m, "dhis2-v1", TO, els)); svc.decideMapping(as(reviewer), m, "APPROVE", "approval:m");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(as(officer), UUID.randomUUID(), m, "2026-10", "orgunit:national", Instant.now().plusSeconds(86400)), "no map, no report");
        UUID u = UUID.randomUUID(); svc.proposeOrgUnit(as(admin), new OrgUnitCommand(u, TO, "orgunit:national", null, "ImspTQPwCqd", "basis:l")); svc.decideOrgUnit(as(reviewer), u, "APPROVE", "approval:u");

        // Accepted only after the receiver's own figures were read back.
        SERVER.reset(Mode.OK);
        var ok = approved(m, "2026-10"); UUID attempt = UUID.randomUUID();
        var sent = svc.send(as(officer), ok.reportId(), attempt);
        assertEquals("SENT", sent.state()); assertEquals("ImspTQPwCqd", sent.externalOrgUnit()); assertTrue(SERVER.bodies.getLast().contains("Partial report: "));
        assertEquals(sent, svc.send(as(officer), ok.reportId(), attempt)); assertEquals(2, SERVER.bodies.size(), "a replay contacts nobody");
        assertEquals("ACCEPTED", svc.reconcile(as(officer), ok.reportId()).state());

        // Part of it refused: shown, and never accepted.
        SERVER.reset(Mode.CONFLICT_IMPORT);
        var part = send(approved(m, "2026-09"));
        assertEquals("SENT", part.state()); assertEquals(1, part.attempts().getLast().conflicts()); assertTrue(part.attempts().getLast().notes().getFirst().startsWith("Data element not in data set"));
        assertEquals("RECONCILIATION_ERROR", svc.reconcile(as(officer), part.reportId()).state());

        // Refused outright: nothing sent; corrected as a new version with a newer mapping.
        SERVER.reset(Mode.CONFLICT_DRY);
        var no = send(approved(m, "2026-08")); assertEquals("SEND_FAILED", no.state());
        UUID m2 = UUID.randomUUID(); svc.proposeMapping(as(admin), new MappingCommand(m2, "dhis2-v2", TO, List.of(els.getFirst())));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.revise(as(officer), UUID.randomUUID(), no.reportId(), m2));
        svc.decideMapping(as(reviewer), m2, "APPROVE", "approval:m2");
        assertEquals(1, svc.revise(as(officer), UUID.randomUUID(), no.reportId(), m2).values().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> send(no), "the replaced version can no longer be sent");

        // No answer: unknown, not sent again on a guess, settled only by asking the receiver.
        SERVER.reset(Mode.HANG_AFTER_STORING);
        var lost = send(approved(m, "2026-07")); assertEquals("OUTCOME_UNKNOWN", lost.state()); assertEquals("UNKNOWN", lost.attempts().getLast().outcome());
        assertThrows(FoundationExceptions.Rejected.class, () -> send(lost)); assertEquals(1, svc.summary(as(reviewer)).outcomeUnknown());
        SERVER.mode = Mode.DOWN_FOR_READING;
        assertThrows(FoundationExceptions.Unavailable.class, () -> svc.reconcile(as(officer), lost.reportId())); assertEquals("OUTCOME_UNKNOWN", svc.detail(as(officer), lost.reportId()).state());
        SERVER.mode = Mode.OK; assertEquals("ACCEPTED", svc.reconcile(as(officer), lost.reportId()).state());
        SERVER.reset(Mode.HANG_BEFORE_STORING);
        var never = send(approved(m, "2026-06")); assertEquals("OUTCOME_UNKNOWN", never.state());
        assertEquals("SEND_FAILED", svc.reconcile(as(officer), never.reportId()).state());
        SERVER.mode = Mode.MALFORMED; assertEquals("OUTCOME_UNKNOWN", send(never).state());
        SERVER.mode = Mode.OK; assertEquals("ACCEPTED", svc.reconcile(as(officer), never.reportId()).state());

        // A crash between leaving and recording: the claim alone keeps the report at "unknown", and blocks a hasty reconciliation.
        var crash = approved(m, "2026-05");
        adminSql("insert into gr_attempt_claim(tenant_id,attempt_id,report_id,sent_by) values (?,?,?,'fixture')", TENANT, UUID.randomUUID(), crash.reportId());
        adminSql("insert into gr_report_event(tenant_id,report_id,state,actor) values (?,?,'OUTCOME_UNKNOWN','fixture')", TENANT, crash.reportId());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.reconcile(as(officer), crash.reportId()));
        var old = approved(m, "2026-04");
        adminSql("insert into gr_attempt_claim(tenant_id,attempt_id,report_id,sent_by,occurred_at) values (?,?,?,'fixture',now()-interval '1 hour')", TENANT, UUID.randomUUID(), old.reportId());
        adminSql("insert into gr_report_event(tenant_id,report_id,state,actor) values (?,?,'OUTCOME_UNKNOWN','fixture')", TENANT, old.reportId());
        assertEquals("SEND_FAILED", svc.reconcile(as(officer), old.reportId()).state());

        assertFalse(IN_TRANSACTION.isEmpty()); assertFalse(IN_TRANSACTION.contains(true), "no network call inside a database transaction");
        assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and audit_event::text like ?", TENANT, "%" + SyntheticDhis2.TOKEN + "%"));
    }
}
