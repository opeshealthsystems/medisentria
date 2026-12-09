package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.ResearchService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-32-T01..T03 against PostgreSQL with the labelled TEST route. Figures are made real through the owning modules. Synthetic data only. */
class ResearchServiceIntegrationTest extends FoundationTestBase {
    @Autowired ResearchService svc;
    @Autowired IndicatorService indicatorSvc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;

    private record Ctx(UUID tenant, String researcher, String reviewer, String vaccinator, String steward, String indicatorReviewer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("res"), subject("gov"), subject("vac"), subject("stw"), subject("irv"));
        grant(t, c.researcher(), "researcher", "research_evaluation"); grant(t, c.reviewer(), "data_governance_reviewer", "research_evaluation");
        grant(t, c.vaccinator(), "vaccinator", "immunisation_programme");
        grant(t, c.steward(), "indicator_steward", "national_indicators"); grant(t, c.indicatorReviewer(), "report_reviewer", "national_indicators");
        return c;
    }
    private void configureSources(Ctx c) {
        String a = subject("ga"), b = subject("gb");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme", "immunisation_programme")) grant(c.tenant(), s, "government_reviewer", purpose);
        UUID pol = UUID.randomUUID();
        surveillance.proposePolicy(c.as(a), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(c.as(b), pol, "APPROVE", "approval:x");
        UUID def = UUID.randomUUID(); malaria.proposeDefinition(c.as(a), def, pol); malaria.decideDefinition(c.as(b), def, "APPROVE", "approval:y");
        UUID sch = UUID.randomUUID();
        immunisation.proposeSchedule(c.as(a), new ImmunisationService.ScheduleCommand(sch, "s", "v1", List.of(new ImmunisationService.DoseRule("PENTA", 1, 0, null, 10, 5)))); immunisation.decideSchedule(c.as(b), sch, "APPROVE", "approval:z");
    }
    private static final String[] FAMILY = { "Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel" };
    private static final String[] GIVEN = { "Anna", "Brice", "Chloe", "Didier", "Estelle", "Fabrice", "Gisele", "Hugues" };
    /** IMMUNISATION_PEOPLE = people and IMMUNISATION_ACTIVE_DOSES = dosed. */
    private void recordPeople(Ctx c, int people, int dosed) {
        for (int i = 0; i < people; i++) {
            var reg = immunisation.registerPerson(c.as(c.vaccinator()), new ImmunisationService.PersonCommand(UUID.randomUUID(), FAMILY[i], GIVEN[i], LocalDate.now().minusDays(200 + 37L * i), i % 2 == 0 ? "female" : "male", "67000010" + i), null);
            if (i < dosed) immunisation.recordDose(c.as(c.vaccinator()), reg.personId(), new ImmunisationService.DoseCommand(UUID.randomUUID(), "PENTA", 1, Instant.now().minus(Duration.ofDays(100)), "batch:B1", "facility:synthetic-1", "ADMINISTERED", "evidence:card-" + UUID.randomUUID()));
        }
    }
    private static final List<String> VARS = List.of("IMMUNISATION_PEOPLE", "IMMUNISATION_ACTIVE_DOSES");
    private ProposeCommand req(UUID id, List<String> vars, String recipient, LocalDate expires) {
        return new ProposeCommand(id, "Immunisation uptake study", "Did uptake change after the 2025 campaign in the synthetic region?", "protocol:SYN-2026-01", "ethics:SYN-IRB-17", "dua:SYN-DUA-3", recipient, vars, 365, expires);
    }
    private ProposeCommand req(UUID id) { return req(id, VARS, "mock:ok", LocalDate.now(ZoneOffset.UTC).plusMonths(6)); }
    private RequestView approvedRequest(Ctx c, UUID id) { svc.propose(c.as(c.researcher()), req(id)); return svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:ethics-1"); }
    private OutputView approvedOutput(Ctx c, UUID req, UUID out) { svc.createOutput(c.as(c.researcher()), out, req, "AGGREGATE", "2026-11", VARS); return svc.decideOutput(c.as(c.reviewer()), out, "APPROVE", "approval:out"); }

    private UUID publishedIndicator(Ctx c, String key) {
        UUID id = UUID.randomUUID();
        indicatorSvc.define(c.as(c.steward()), new IndicatorService.DefineCommand(id, key, 1, "Dose coverage", "IMMUNISATION_ACTIVE_DOSES", "IMMUNISATION_PEOPLE", List.of(), "PERCENT", "% of registered people", "ref:synthetic-methods-note"));
        indicatorSvc.addFixture(c.as(c.steward()), id, new IndicatorService.FixtureCommand(UUID.randomUUID(), "sample", 6L, 8L, 0L, "VALUE", new BigDecimal("75.0")));
        indicatorSvc.addFixture(c.as(c.steward()), id, new IndicatorService.FixtureCommand(UUID.randomUUID(), "empty", 1L, 0L, 0L, "UNDEFINED", null));
        indicatorSvc.decide(c.as(c.indicatorReviewer()), id, "PUBLISH", "approval:pub");
        return id;
    }
    private EvaluationCommand eval(UUID id, int version, List<UUID> ind, String findings) { return new EvaluationCommand(id, "uptake-evaluation", version, "Did coverage change?", "2025-01", "2025-12", ind, findings); }

    @Test void requestApprovedThenAggregateOutputIsReleasedAndReconciled() { // MS-32-T01
        Ctx c = ctx(); configureSources(c); recordPeople(c, 8, 3); UUID id = UUID.randomUUID(), out = UUID.randomUUID();
        var r = svc.propose(c.as(c.researcher()), req(id));
        assertEquals("PROPOSED", r.state()); assertEquals(VARS.stream().sorted().toList(), r.variables()); assertEquals(64, r.contentHash().length()); assertEquals(c.researcher(), r.proposedBy());
        assertEquals(r, svc.propose(c.as(c.researcher()), req(id)), "replay returns the stored request");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(c.researcher()), UUID.randomUUID(), id, "AGGREGATE", "2026-11", VARS), "an unapproved request releases nothing");
        assertEquals(1, denials(c.tenant(), "REQUEST_NOT_APPROVED"));
        var a = svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:ethics-1");
        assertEquals("APPROVED", a.state()); assertEquals(c.reviewer(), a.decidedBy()); assertEquals(a, svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:ethics-1"), "replay");
        var o = svc.createOutput(c.as(c.researcher()), out, id, "AGGREGATE", "2026-11", VARS);
        assertEquals("DRAFT", o.state()); assertEquals("AGGREGATE", o.level()); assertEquals(2, o.figures().size());
        assertEquals(8L, o.figures().stream().filter(f -> f.variable().equals("IMMUNISATION_PEOPLE")).findFirst().get().value());
        var small = o.figures().stream().filter(f -> f.variable().equals("IMMUNISATION_ACTIVE_DOSES")).findFirst().get();
        assertEquals("SUPPRESSED", small.status()); assertNull(small.value(), "a small count is withheld, not shown and not zero");
        assertEquals(o, svc.createOutput(c.as(c.researcher()), out, id, "AGGREGATE", "2026-11", VARS), "replay changes nothing");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.sendOutput(c.as(c.researcher()), out, UUID.randomUUID()), "an unapproved output cannot be sent");
        assertEquals(1, denials(c.tenant(), "NOT_APPROVED_FOR_SENDING"));
        assertEquals("APPROVED", svc.decideOutput(c.as(c.reviewer()), out, "APPROVE", "approval:out").state());
        UUID attempt = UUID.randomUUID();
        var sent = svc.sendOutput(c.as(c.researcher()), out, attempt);
        assertEquals("SENT", sent.state(), "an accepted transfer is only sent"); assertEquals(sent, svc.sendOutput(c.as(c.researcher()), out, attempt), "the same attempt is not sent twice");
        assertEquals("RECONCILED", svc.reconcileOutput(c.as(c.researcher()), out, "receipt:syn-1").state());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1L, rep.requestsByState().get("APPROVED")); assertEquals(1L, rep.outputsByState().get("RECONCILED")); assertEquals(1, rep.approvedStudies().size()); assertEquals(1L, rep.approvedStudies().getFirst().outputsReleased());
        assertEquals(1L, rep.figuresSuppressed()); assertEquals(1, svc.list(c.as(c.researcher())).size()); assertEquals(1, svc.detail(c.as(c.reviewer()), id).outputs().size());
        assertEquals(2, svc.outputDetail(c.as(c.reviewer()), out).figures().size());
    }

    @Test void invariantNegativesIdentifiersPatientLevelApprovedListAndRevocation() { // MS-32-T02
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        LocalDate soon = LocalDate.now(ZoneOffset.UTC).plusMonths(6);
        // Identifiers are refused in variables and in free text, before anything is stored.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.researcher()), req(UUID.randomUUID(), List.of("IMMUNISATION_PEOPLE", "patient_name"), "mock:ok", soon)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.researcher()), new ProposeCommand(UUID.randomUUID(), "Study", "Contact jane@example.org about the cohort", "protocol:p", "ethics:e", "dua:d", "mock:ok", VARS, 30, soon)));
        assertEquals(2, denials(c.tenant(), "IDENTIFIER_REQUESTED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.researcher()), req(UUID.randomUUID(), List.of("PATIENT_RECORDS"), "mock:ok", soon)));
        assertEquals(1, denials(c.tenant(), "UNKNOWN_VARIABLE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.researcher()), req(UUID.randomUUID(), VARS, "nowhere:x", soon)));
        assertEquals(1, denials(c.tenant(), "UNKNOWN_DESTINATION"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.researcher()), req(UUID.randomUUID(), VARS, "mock:ok", LocalDate.now(ZoneOffset.UTC))));
        assertEquals(1, denials(c.tenant(), "EXPIRY_NOT_IN_FUTURE"));
        assertEquals(0, adminCount("select count(*) from rs_request where tenant_id=?", c.tenant()), "refused requests are not stored");
        // Not by the proposer even holding the reviewer role; step-up needed; the researcher role cannot decide.
        String dual = subject("dual"); grant(c.tenant(), dual, "researcher", "research_evaluation"); grant(c.tenant(), dual, "data_governance_reviewer", "research_evaluation");
        UUID own = UUID.randomUUID(); svc.propose(c.as(dual), req(own));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(dual), own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_RESEARCH"));
        svc.propose(c.as(c.researcher()), req(id));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:nomfa"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.researcher()), id, "APPROVE", "approval:x"));
        svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:ethics-1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), id, "REJECT", "approval:late"), "a decided request does not change");
        // Output rules: aggregate only, approved variables only, requester only.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(c.researcher()), UUID.randomUUID(), id, "PATIENT", "2026-11", VARS));
        assertEquals(1, denials(c.tenant(), "PATIENT_LEVEL_OUTPUT_NOT_ALLOWED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(c.researcher()), UUID.randomUUID(), id, "AGGREGATE", "2026-11", List.of("MALARIA_DEATHS")));
        assertEquals(1, denials(c.tenant(), "VARIABLE_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(c.researcher()), UUID.randomUUID(), id, "AGGREGATE", "2026-11", List.of("IMMUNISATION_PEOPLE", "date_of_birth")));
        assertEquals(3, denials(c.tenant(), "IDENTIFIER_REQUESTED"));
        String other = subject("res2"); grant(c.tenant(), other, "researcher", "research_evaluation");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(other), UUID.randomUUID(), id, "AGGREGATE", "2026-11", VARS));
        assertEquals(1, denials(c.tenant(), "OUTPUT_REQUESTER_MISMATCH"));
        // An output cannot be approved by whoever asked for it; it cannot be sent without step-up.
        svc.decide(c.as(c.reviewer()), own, "APPROVE", "approval:ethics-2");
        UUID dualOut = UUID.randomUUID(); svc.createOutput(c.as(dual), dualOut, own, "AGGREGATE", "2026-10", VARS);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideOutput(c.as(dual), dualOut, "APPROVE", "approval:self-out"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_OUTPUT"));
        UUID out = UUID.randomUUID(); svc.createOutput(c.as(c.researcher()), out, id, "AGGREGATE", "2026-11", VARS); svc.decideOutput(c.as(c.reviewer()), out, "APPROVE", "approval:out");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.sendOutput(principal(c.tenant(), c.researcher(), false), out, UUID.randomUUID()));
        // Revocation stops release: an approved output cannot be sent afterwards and nothing new can be prepared.
        assertEquals("REVOKED", svc.revoke(c.as(c.reviewer()), id, "approval:revoke").state());
        assertEquals("REVOKED", svc.revoke(c.as(c.reviewer()), id, "approval:revoke").state(), "replay");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.sendOutput(c.as(c.researcher()), out, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(c.researcher()), UUID.randomUUID(), id, "AGGREGATE", "2026-09", VARS));
        assertEquals(2, denials(c.tenant(), "ACCESS_REVOKED"));
        UUID pending = UUID.randomUUID(); svc.propose(c.as(c.researcher()), req(pending));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.revoke(c.as(c.reviewer()), pending, "approval:r"), "only an approved request can be revoked");
        assertEquals(1, denials(c.tenant(), "REQUEST_NOT_APPROVED"));
        assertEquals(1L, svc.report(c.as(c.reviewer())).requestsByState().get("REVOKED"));
        // Records are append-only; no patient-level column exists.
        assertThrows(Exception.class, () -> adminSql("update rs_output_figure set figure_value=1 where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("delete from rs_request_event where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("insert into rs_output(tenant_id,output_id,request_id,period,level,definition_hash,content_hash,created_by) values (?,?,?,'2026-11','PATIENT','a','b','x')", c.tenant(), UUID.randomUUID(), id));
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'rs\\_%' and column_name in ('patient_id','person_id','subject','name','date_of_birth')"));
    }

    @Test void expiryStopsReleaseAndMissingFiguresAreNeverZero() { // MS-32-T02 continued
        Ctx c = ctx(); UUID id = UUID.randomUUID(), out = UUID.randomUUID();
        approvedRequest(c, id);
        var o = svc.createOutput(c.as(c.researcher()), out, id, "AGGREGATE", "2026-11", VARS);
        assertTrue(o.figures().stream().allMatch(f -> f.value() == null && f.status().equals("NOT_CONFIGURED")), "nothing configured: every figure is missing, none is zero");
        assertEquals(2L, svc.report(c.as(c.reviewer())).figuresNotConfigured());
        // Fixtures with a past expiry (a request approved earlier whose access has since lapsed, and one still waiting).
        UUID lapsed = UUID.randomUUID(), waiting = UUID.randomUUID(), lapsedOut = UUID.randomUUID();
        for (UUID r : List.of(lapsed, waiting)) {
            adminSql("insert into rs_request(tenant_id,request_id,title,research_question,protocol_ref,ethics_ref,data_use_agreement_ref,recipient_ref,retention_days,expires_on,content_hash,created_by) values (?,?,'Old study','Question','protocol:p','ethics:e','dua:d','mock:ok',30,current_date-1,?,?)",
                c.tenant(), r, "a".repeat(64), c.researcher());
            adminSql("insert into rs_request_variable(tenant_id,request_id,variable_key) values (?,?,'IMMUNISATION_PEOPLE')", c.tenant(), r);
        }
        adminSql("insert into rs_request_event(tenant_id,request_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:old','fixture')", c.tenant(), lapsed);
        assertEquals("EXPIRED", svc.detail(c.as(c.reviewer()), lapsed).state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.createOutput(c.as(c.researcher()), lapsedOut, lapsed, "AGGREGATE", "2026-11", List.of("IMMUNISATION_PEOPLE")));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), waiting, "APPROVE", "approval:too-late"));
        assertEquals(2, denials(c.tenant(), "ACCESS_EXPIRED"));
        assertEquals(1, svc.report(c.as(c.reviewer())).requestsByState().get("EXPIRED"));
        // An output prepared while access was valid can still be approved by the reviewer.
        svc.decideOutput(c.as(c.reviewer()), out, "APPROVE", "approval:out");
        assertEquals("APPROVED", svc.outputDetail(c.as(c.researcher()), out).state());
    }

    @Test void failingReceiverIsRecordedAndNothingIsCalledReceived() { // MS-32-T02 continued
        Ctx c = ctx(); UUID id = UUID.randomUUID(), out = UUID.randomUUID();
        svc.propose(c.as(c.researcher()), req(id, VARS, "mock:fail", LocalDate.now(ZoneOffset.UTC).plusMonths(1))); svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:ok");
        approvedOutput(c, id, out);
        assertEquals("SEND_FAILED", svc.sendOutput(c.as(c.researcher()), out, UUID.randomUUID()).state());
        assertEquals("SEND_FAILED", svc.sendOutput(c.as(c.researcher()), out, UUID.randomUUID()).state(), "a retry is a new attempt");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcileOutput(c.as(c.researcher()), out, "receipt:none"));
        assertEquals(1, denials(c.tenant(), "NOTHING_TO_RECONCILE"));
        assertEquals(2, svc.outputDetail(c.as(c.researcher()), out).attempts());
    }

    @Test void programmeEvaluationIsVersionedCitesPublishedIndicatorsAndNeedsApproval() { // MS-32-T01 / T02 evaluation
        Ctx c = ctx(); UUID ind = publishedIndicator(c, "dose-coverage"), e1 = UUID.randomUUID(), e2 = UUID.randomUUID();
        var v1 = svc.proposeEvaluation(c.as(c.researcher()), eval(e1, 1, List.of(ind), "Coverage rose in 2025 compared with 2024."));
        assertEquals("PROPOSED", v1.state()); assertEquals(1, v1.indicators().size()); assertEquals("PUBLISHED", v1.indicators().getFirst().state());
        assertEquals(v1, svc.proposeEvaluation(c.as(c.researcher()), eval(e1, 1, List.of(ind), "Coverage rose in 2025 compared with 2024.")), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeEvaluation(c.as(c.researcher()), eval(e1, 1, List.of(ind), "A different finding.")));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeEvaluation(c.as(c.researcher()), eval(e2, 2, List.of(ind), "Second version.")), "version 2 needs an approved version 1");
        assertEquals(1, denials(c.tenant(), "PREVIOUS_VERSION_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeEvaluation(c.as(c.researcher()), eval(UUID.randomUUID(), 1, List.of(ind), "Same version again.")));
        assertEquals(1, denials(c.tenant(), "VERSION_EXISTS"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeEvaluation(c.as(c.researcher()), new EvaluationCommand(UUID.randomUUID(), "unknown-key", 1, "Question", "2025-01", "2025-12", List.of(UUID.randomUUID()), "Unknown indicator.")));
        assertEquals(1, denials(c.tenant(), "INDICATOR_NOT_PUBLISHED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeEvaluation(c.as(c.researcher()), new EvaluationCommand(UUID.randomUUID(), "other-evaluation", 1, "Question", "2025-01", "2025-12", List.of(ind), "Call 0612345678 for the cohort list.")));
        assertEquals(1, denials(c.tenant(), "IDENTIFIER_IN_FINDINGS"));
        String dual = subject("dualev"); grant(c.tenant(), dual, "researcher", "research_evaluation"); grant(c.tenant(), dual, "data_governance_reviewer", "research_evaluation");
        UUID own = UUID.randomUUID(); svc.proposeEvaluation(c.as(dual), new EvaluationCommand(own, "self-evaluation", 1, "Question", "2025-01", "2025-12", List.of(ind), "Findings."));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideEvaluation(c.as(dual), own, "APPROVE", "approval:x"), "not by the author");
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_EVALUATION"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideEvaluation(principal(c.tenant(), c.reviewer(), false), e1, "APPROVE", "approval:nomfa"));
        var ok = svc.decideEvaluation(c.as(c.reviewer()), e1, "APPROVE", "approval:eval-1");
        assertEquals("APPROVED", ok.state()); assertFalse(ok.superseded()); assertEquals(ok, svc.decideEvaluation(c.as(c.reviewer()), e1, "APPROVE", "approval:eval-1"));
        var v2 = svc.proposeEvaluation(c.as(c.researcher()), eval(e2, 2, List.of(ind), "Coverage rose further in the second half."));
        assertEquals(2, v2.version()); svc.decideEvaluation(c.as(c.reviewer()), e2, "APPROVE", "approval:eval-2");
        assertTrue(svc.evaluationDetail(c.as(c.researcher()), e1).superseded(), "an older version is superseded by a newer approved one, never edited");
        assertEquals(3, svc.evaluations(c.as(c.reviewer())).size()); assertEquals(2L, svc.report(c.as(c.reviewer())).evaluationsByState().get("APPROVED"));
        assertThrows(Exception.class, () -> adminSql("update rs_evaluation set findings='x' where tenant_id=?", c.tenant()));
    }
    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-32-T03
        Ctx a = ctx(), b = ctx(); UUID id = UUID.randomUUID(), out = UUID.randomUUID();
        approvedRequest(a, id); svc.createOutput(a.as(a.researcher()), out, id, "AGGREGATE", "2026-11", VARS);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(a.as(a.researcher()), req(id, VARS, "mock:ok", LocalDate.now(ZoneOffset.UTC).plusMonths(2))));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.createOutput(a.as(a.researcher()), out, id, "AGGREGATE", "2026-10", VARS));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.researcher()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.outputDetail(b.as(b.reviewer()), out));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(b.as(b.reviewer()), id, "APPROVE", "approval:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.createOutput(b.as(b.researcher()), UUID.randomUUID(), id, "AGGREGATE", "2026-11", VARS));
        assertTrue(svc.list(b.as(b.researcher())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.propose(a.as(a.reviewer()), req(UUID.randomUUID())), "a reviewer does not propose");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideOutput(a.as(a.researcher()), out, "APPROVE", "approval:x"), "a researcher does not approve");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.sendOutput(a.as(a.reviewer()), out, UUID.randomUUID()), "a reviewer does not send");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        UUID sent = UUID.randomUUID(), attempt = UUID.randomUUID(); approvedOutput(a, id, sent);
        svc.sendOutput(a.as(a.researcher()), sent, attempt);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.sendOutput(a.as(a.researcher()), out, attempt), "an attempt id belongs to one output");
        assertEquals(1, adminCount("select count(*) from rs_attempt where tenant_id=?", a.tenant()));
        assertEquals(0, adminCount("select count(*) from rs_request where tenant_id=?", b.tenant()));
    }
}
