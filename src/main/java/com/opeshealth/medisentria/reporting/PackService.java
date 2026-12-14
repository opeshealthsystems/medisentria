package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-35 programme configuration and case definitions. A programme pack REFERENCES an approved case policy, an approved workflow definition, optionally an approved form and a
 * published code set release; it never copies them. Invariants: failing fixtures block progress; clinical sign-off and authority approval are given by different people, neither of
 * them the author, and authority approval needs step-up; a SYNTHETIC pack is never activated in a tenant marked production (the mode is written by privileged provisioning only);
 * one ACTIVE pack per programme at a time, and activating a new one retires the previous with an effective date, so a case keeps the pack version it was classified under
 * (the pack active on any date is answered from the recorded events); every state change is an append-only event. Gap: fixtures cover the case policy rules (code identity and
 * notification timeliness); workflow and form references are checked for approval, not simulated.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PackService {
    static final String PURPOSE_NAME = "programme_definitions";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement DRAFT = Gate.Requirement.of(Set.of("programme_steward"), PURPOSE, false);
    public static final Gate.Requirement FIXTURES = Gate.Requirement.of(Set.of("programme_steward"), PURPOSE, false);
    public static final Gate.Requirement SIGN = Gate.Requirement.of(Set.of("clinical_reviewer"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement ACTIVATE = Gate.Requirement.of(Set.of("programme_steward"), PURPOSE, false);
    public static final Gate.Requirement RETIRE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("programme_steward", "clinical_reviewer", "government_reviewer"), PURPOSE, false);

    public record FixtureDef(String fixtureId, String label, String codeSystem, String codeVersion, String conditionCode, Integer hoursToNotify, boolean expectMatch, Boolean expectOnTime) {}
    public record DraftCommand(UUID packId, String programmeRef, String versionLabel, String environment, UUID casePolicyId, UUID workflowDefId, UUID formId, UUID valueSetReleaseId, String reportPolicyRef, List<FixtureDef> fixtures) {}
    public record FixtureView(String fixtureId, String label, String codeSystem, String codeVersion, String conditionCode, Integer hoursToNotify, boolean expectMatch, Boolean expectOnTime, Boolean passed) {}
    public record RunSummary(UUID runId, int total, int failed, boolean passed, Instant at) {}
    public record EventView(String state, String actor, String approvalRef, LocalDate effectiveFrom, LocalDate effectiveTo, Instant at) {}
    public record PackView(UUID packId, String programmeRef, String versionLabel, String environment, String state,
                           UUID casePolicyId, String diseaseCode, String codeSystem, String codeVersion, int notifyWithinHours,
                           UUID workflowDefId, String workflowKey, int workflowVersion, UUID formId, String formKey, Integer formVersion,
                           UUID valueSetReleaseId, String valueSetSystem, String valueSetVersion, String reportPolicyRef, String authoredBy,
                           String clinicalSigner, String authorityApprover, String approvalRef, LocalDate effectiveFrom, LocalDate effectiveTo,
                           RunSummary run, List<FixtureView> fixtures, List<EventView> history) {}
    public record ActiveAt(String programmeRef, LocalDate date, PackView pack) {}
    public record ActiveRow(String programmeRef, UUID packId, String versionLabel, String environment, LocalDate effectiveFrom) {}
    public record ApprovalRow(UUID packId, String programmeRef, String versionLabel, String clinicalSigner, String authorityApprover, String approvalRef) {}
    public record RefItem(UUID id, String label) {}
    public record References(List<RefItem> policies, List<RefItem> workflows, List<RefItem> forms, List<RefItem> valueSets) {}
    public record Report(long packs, Map<String, Long> byState, List<ActiveRow> active, List<ApprovalRow> approvals, long fixtureRuns, long failedFixtureRuns) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final SurveillanceService surveillance;
    public PackService(JdbcTemplate db, Gate gate, AuditService audit, SurveillanceService surveillance) { this.db = db; this.gate = gate; this.audit = audit; this.surveillance = surveillance; }

    private static final String STATE = "coalesce((select e.state from pk_pack_event e where e.tenant_id=k.tenant_id and e.pack_id=k.pack_id order by e.seq desc limit 1),'DRAFT')";

    private record Head(String programmeRef, String versionLabel, String environment, UUID casePolicyId, UUID workflowDefId, UUID formId, UUID valueSetReleaseId, String reportPolicyRef, String authoredBy, String state) {}

    private static LocalDate day(java.sql.Date d) { return d == null ? null : d.toLocalDate(); }

    /** One pack for in-process composition by programme modules. The caller enforces its own authorisation. */
    public PackView packFor(Principal p, UUID id) { return pack(p, id); }

    private PackView pack(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var heads = db.query("select k.programme_ref,k.version_label,k.environment,k.case_policy_id,k.workflow_def_id,k.form_id,k.value_set_release_id,k.report_policy_ref,k.authored_by," + STATE + " as st from pk_pack k where k.tenant_id=? and k.pack_id=?",
            (rs, i) -> new Head(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getString("st")), t, id);
        if (heads.isEmpty()) throw new FoundationExceptions.Missing();
        Head h = heads.getFirst();
        var policy = surveillance.policyFor(p, h.casePolicyId());
        var wf = db.query("select workflow_key,version from wf_definition where tenant_id=? and def_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2) }, t, h.workflowDefId()).getFirst();
        String formKey = null; Integer formVersion = null;
        if (h.formId() != null) { var f = db.query("select form_key,version from fm_form where tenant_id=? and form_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2) }, t, h.formId()).getFirst(); formKey = (String) f[0]; formVersion = (Integer) f[1]; }
        String vsSystem = null, vsVersion = null;
        if (h.valueSetReleaseId() != null) { var v = db.query("select system_uri,version from terminology_release where tenant_id=? and release_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, t, h.valueSetReleaseId()).getFirst(); vsSystem = v[0]; vsVersion = v[1]; }
        List<EventView> history = db.query("select state,actor,approval_ref,effective_from,effective_to,occurred_at from pk_pack_event where tenant_id=? and pack_id=? order by seq",
            (rs, i) -> new EventView(rs.getString(1), rs.getString(2), rs.getString(3), day(rs.getDate(4)), day(rs.getDate(5)), rs.getTimestamp(6).toInstant()), t, id);
        String clinical = null, authority = null, approvalRef = null; LocalDate from = null, to = null;
        for (EventView e : history) {
            switch (e.state()) {
                case "CLINICALLY_SIGNED" -> clinical = e.actor();
                case "AUTHORITY_APPROVED" -> { authority = e.actor(); approvalRef = e.approvalRef(); }
                case "ACTIVE" -> from = e.effectiveFrom();
                case "RETIRED" -> to = e.effectiveTo();
                default -> { }
            }
        }
        var runs = db.query("select run_id,total,failed,passed,created_at from pk_fixture_run where tenant_id=? and pack_id=? order by created_at desc, run_id limit 1",
            (rs, i) -> new RunSummary(rs.getObject(1, UUID.class), rs.getInt(2), rs.getInt(3), rs.getBoolean(4), rs.getTimestamp(5).toInstant()), t, id);
        RunSummary run = runs.isEmpty() ? null : runs.getFirst();
        List<FixtureView> fixtures = run == null
            ? db.query("select f.fixture_id,f.label,f.code_system,f.code_version,f.condition_code,f.hours_to_notify,f.expect_match,f.expect_on_time from pk_fixture f where f.tenant_id=? and f.pack_id=? order by f.fixture_id",
                (rs, i) -> new FixtureView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), (Integer) rs.getObject(6), rs.getBoolean(7), (Boolean) rs.getObject(8), null), t, id)
            : db.query("select f.fixture_id,f.label,f.code_system,f.code_version,f.condition_code,f.hours_to_notify,f.expect_match,f.expect_on_time,"
                + "(select r.passed from pk_fixture_result r where r.tenant_id=f.tenant_id and r.run_id=? and r.fixture_id=f.fixture_id) as ok from pk_fixture f where f.tenant_id=? and f.pack_id=? order by f.fixture_id",
                (rs, i) -> new FixtureView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), (Integer) rs.getObject(6), rs.getBoolean(7), (Boolean) rs.getObject(8), (Boolean) rs.getObject("ok")), run.runId(), t, id);
        return new PackView(id, h.programmeRef(), h.versionLabel(), h.environment(), h.state(), h.casePolicyId(), policy.diseaseCode(), policy.codeSystem(), policy.codeVersion(), policy.notifyWithinHours(),
            h.workflowDefId(), (String) wf[0], (Integer) wf[1], h.formId(), formKey, formVersion, h.valueSetReleaseId(), vsSystem, vsVersion, h.reportPolicyRef(), h.authoredBy(),
            clinical, authority, approvalRef, from, to, run, fixtures, history);
    }

    private void event(Principal p, UUID packId, String state, String approvalRef, LocalDate from, LocalDate to, UUID supersededBy) {
        db.update("insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from,effective_to,superseded_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), packId, state, approvalRef, p.actor(),
            from == null ? null : java.sql.Date.valueOf(from), to == null ? null : java.sql.Date.valueOf(to), supersededBy);
    }

    private boolean productionTenant(UUID tenant) {
        var rows = db.queryForList("select deployment_mode from pk_tenant_setting where tenant_id=? order by seq desc limit 1", String.class, tenant);
        return !rows.isEmpty() && rows.getFirst().equals("PRODUCTION");
    }

    /** Every governed piece the pack points at must be approved or published. A reference to another tenant's record does not exist (HTTP 404). */
    private void checkReferences(Principal p, String action, String ref, UUID policyId, UUID wfId, UUID formId, UUID vsId) {
        UUID t = p.scope().tenantId();
        if (!surveillance.policyFor(p, policyId).state().equals("APPROVED")) throw gate.reject(p, action, "pk_pack", ref, PURPOSE_NAME, "CASE_POLICY_NOT_APPROVED");
        var wf = db.queryForList("select coalesce((select e.state from wf_definition_event e where e.tenant_id=d.tenant_id and e.def_id=d.def_id order by e.seq desc limit 1),'PROPOSED') from wf_definition d where d.tenant_id=? and d.def_id=?", String.class, t, wfId);
        if (wf.isEmpty()) throw new FoundationExceptions.Missing();
        if (!wf.getFirst().equals("APPROVED")) throw gate.reject(p, action, "pk_pack", ref, PURPOSE_NAME, "WORKFLOW_NOT_APPROVED");
        if (formId != null) {
            var f = db.queryForList("select coalesce((select e.state from fm_form_event e where e.tenant_id=d.tenant_id and e.form_id=d.form_id order by e.seq desc limit 1),'PROPOSED') from fm_form d where d.tenant_id=? and d.form_id=?", String.class, t, formId);
            if (f.isEmpty()) throw new FoundationExceptions.Missing();
            if (!f.getFirst().equals("APPROVED")) throw gate.reject(p, action, "pk_pack", ref, PURPOSE_NAME, "FORM_NOT_APPROVED");
        }
        if (vsId != null) {
            var r = db.queryForList("select system_uri from terminology_release where tenant_id=? and release_id=?", String.class, t, vsId);
            if (r.isEmpty()) throw new FoundationExceptions.Missing();
            var head = db.queryForList("select release_id from terminology_active where tenant_id=? and system_uri=? order by seq desc limit 1", UUID.class, t, r.getFirst());
            if (head.isEmpty() || !head.getFirst().equals(vsId)) throw gate.reject(p, action, "pk_pack", ref, PURPOSE_NAME, "VALUE_SET_NOT_PUBLISHED");
        }
    }

    private static List<FixtureDef> normalised(List<FixtureDef> in) {
        return in.stream().map(f -> new FixtureDef(f.fixtureId(), f.label() == null ? null : f.label().trim(), f.codeSystem(), f.codeVersion(), f.conditionCode(), f.hoursToNotify(), f.expectMatch(), f.expectOnTime()))
            .sorted(Comparator.comparing(FixtureDef::fixtureId)).toList();
    }

    @Transactional
    public PackView draft(Principal p, DraftCommand c) {
        gate.require(p, "PACK_DRAFT", DRAFT);
        Check.required(c, "command"); Check.required(c.packId(), "packId"); Check.match(c.programmeRef(), Check.CODE, "programmeRef"); Check.match(c.versionLabel(), Check.CODE, "versionLabel");
        Check.in(c.environment(), Set.of("SYNTHETIC", "PRODUCTION"), "environment"); Check.required(c.casePolicyId(), "casePolicyId"); Check.required(c.workflowDefId(), "workflowDefId"); Check.match(c.reportPolicyRef(), Check.REF, "reportPolicyRef");
        if (c.fixtures() == null || c.fixtures().size() > 50) throw new IllegalArgumentException("Invalid fixtures");
        Set<String> ids = new HashSet<>();
        for (FixtureDef f : c.fixtures()) {
            Check.match(f.fixtureId(), Check.CODE, "fixtureId"); Check.text(f.label(), 120, "label"); Check.text(f.codeSystem(), 160, "codeSystem"); Check.text(f.codeVersion(), 80, "codeVersion"); Check.text(f.conditionCode(), 80, "conditionCode");
            if (!ids.add(f.fixtureId()) || (f.hoursToNotify() != null && (f.hoursToNotify() < 0 || f.hoursToNotify() > 100000))) throw new IllegalArgumentException("Invalid fixtures");
            if (f.expectOnTime() != null && (!f.expectMatch() || f.hoursToNotify() == null)) throw new IllegalArgumentException("Invalid fixtures");
        }
        UUID t = p.scope().tenantId();
        var prior = db.queryForList("select 1 from pk_pack where tenant_id=? and pack_id=?", Integer.class, t, c.packId());
        if (!prior.isEmpty()) {
            PackView v = pack(p, c.packId());
            boolean same = v.programmeRef().equals(c.programmeRef()) && v.versionLabel().equals(c.versionLabel()) && v.environment().equals(c.environment()) && v.casePolicyId().equals(c.casePolicyId())
                && v.workflowDefId().equals(c.workflowDefId()) && Objects.equals(v.formId(), c.formId()) && Objects.equals(v.valueSetReleaseId(), c.valueSetReleaseId()) && v.reportPolicyRef().equals(c.reportPolicyRef())
                && normalised(v.fixtures().stream().map(f -> new FixtureDef(f.fixtureId(), f.label(), f.codeSystem(), f.codeVersion(), f.conditionCode(), f.hoursToNotify(), f.expectMatch(), f.expectOnTime())).toList()).equals(normalised(c.fixtures()));
            if (same) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pk_pack where tenant_id=? and programme_ref=? and version_label=?", Integer.class, t, c.programmeRef(), c.versionLabel()).isEmpty()) throw new FoundationExceptions.Conflict("PACK_VERSION_EXISTS");
        checkReferences(p, "PACK_DRAFT", c.packId().toString(), c.casePolicyId(), c.workflowDefId(), c.formId(), c.valueSetReleaseId());
        boolean pos = c.fixtures().stream().anyMatch(FixtureDef::expectMatch), neg = c.fixtures().stream().anyMatch(f -> !f.expectMatch());
        if (!pos || !neg) throw gate.reject(p, "PACK_DRAFT", "pk_pack", c.packId().toString(), PURPOSE_NAME, "FIXTURE_COVERAGE_INCOMPLETE");
        db.update("insert into pk_pack(tenant_id,pack_id,programme_ref,version_label,environment,case_policy_id,workflow_def_id,form_id,value_set_release_id,report_policy_ref,authored_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, c.packId(), c.programmeRef(), c.versionLabel(), c.environment(), c.casePolicyId(), c.workflowDefId(), c.formId(), c.valueSetReleaseId(), c.reportPolicyRef(), p.actor());
        for (FixtureDef f : normalised(c.fixtures()))
            db.update("insert into pk_fixture(tenant_id,pack_id,fixture_id,label,code_system,code_version,condition_code,hours_to_notify,expect_match,expect_on_time) values (?,?,?,?,?,?,?,?,?,?)",
                t, c.packId(), f.fixtureId(), f.label(), f.codeSystem(), f.codeVersion(), f.conditionCode(), f.hoursToNotify(), f.expectMatch(), f.expectOnTime());
        audit.record(p, "PACK_DRAFT", "pk_pack", c.packId().toString(), PURPOSE_NAME, "DRAFT");
        return pack(p, c.packId());
    }

    /** Evaluates the supplied sample cases against the referenced policy and records every result. Only a fully passing run advances the pack. */
    @Transactional
    public PackView runFixtures(Principal p, UUID packId, UUID runId) {
        gate.require(p, "PACK_FIXTURES", FIXTURES);
        Check.required(packId, "packId"); Check.required(runId, "runId");
        UUID t = p.scope().tenantId();
        PackView v = pack(p, packId);
        var existing = db.queryForList("select pack_id from pk_fixture_run where tenant_id=? and run_id=?", UUID.class, t, runId);
        if (!existing.isEmpty()) { if (existing.getFirst().equals(packId)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!v.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        var policy = new PackRules.Policy(v.codeSystem(), v.codeVersion(), v.diseaseCode(), v.notifyWithinHours());
        int failed = 0; List<Object[]> results = new ArrayList<>();
        for (FixtureView f : v.fixtures()) {
            var o = PackRules.evaluate(policy, new PackRules.Sample(f.codeSystem(), f.codeVersion(), f.conditionCode(), f.hoursToNotify()));
            boolean ok = PackRules.passes(o, f.expectMatch(), f.expectOnTime());
            if (!ok) failed++;
            results.add(new Object[] { f.fixtureId(), ok, o.match(), o.onTime() });
        }
        boolean passed = failed == 0;
        db.update("insert into pk_fixture_run(tenant_id,run_id,pack_id,total,failed,passed,run_by) values (?,?,?,?,?,?,?)", t, runId, packId, v.fixtures().size(), failed, passed, p.actor());
        for (Object[] r : results) db.update("insert into pk_fixture_result(tenant_id,run_id,fixture_id,passed,actual_match,actual_on_time) values (?,?,?,?,?,?)", t, runId, r[0], r[1], r[2], r[3]);
        if (passed) event(p, packId, "FIXTURES_PASSED", null, null, null, null);
        audit.record(p, "PACK_FIXTURES", "pk_pack", packId.toString(), PURPOSE_NAME, passed ? "PASSED" : "FAILED");
        return pack(p, packId);
    }

    @Transactional
    public PackView clinicalSignOff(Principal p, UUID id, String approvalRef) {
        gate.require(p, "PACK_SIGN", SIGN);
        Check.required(id, "packId"); Check.match(approvalRef, Check.REF, "approvalRef");
        PackView v = pack(p, id);
        if (v.state().equals("CLINICALLY_SIGNED")) return v;
        if (v.state().equals("DRAFT")) throw gate.reject(p, "PACK_SIGN", "pk_pack", id.toString(), PURPOSE_NAME, "FIXTURES_NOT_PASSED");
        if (!v.state().equals("FIXTURES_PASSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.authoredBy())) throw gate.reject(p, "PACK_SIGN", "pk_pack", id.toString(), PURPOSE_NAME, "SELF_SIGN_OFF_PACK");
        event(p, id, "CLINICALLY_SIGNED", approvalRef, null, null, null);
        audit.record(p, "PACK_SIGN", "pk_pack", id.toString(), PURPOSE_NAME, "CLINICALLY_SIGNED");
        return pack(p, id);
    }

    @Transactional
    public PackView authorityApproval(Principal p, UUID id, String approvalRef) {
        gate.require(p, "PACK_APPROVE", APPROVE);
        Check.required(id, "packId"); Check.match(approvalRef, Check.REF, "approvalRef");
        PackView v = pack(p, id);
        if (v.state().equals("AUTHORITY_APPROVED")) return v;
        if (!v.state().equals("CLINICALLY_SIGNED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.authoredBy()) || p.actor().equals(v.clinicalSigner())) throw gate.reject(p, "PACK_APPROVE", "pk_pack", id.toString(), PURPOSE_NAME, "SIGN_OFF_NOT_INDEPENDENT");
        event(p, id, "AUTHORITY_APPROVED", approvalRef, null, null, null);
        audit.record(p, "PACK_APPROVE", "pk_pack", id.toString(), PURPOSE_NAME, "AUTHORITY_APPROVED");
        return pack(p, id);
    }

    /** Activates an approved pack from a date. The previous active pack of the same programme is retired with the same date, so classifications made earlier stay with the pack in force then. */
    @Transactional
    public PackView activate(Principal p, UUID id, String approvalRef, LocalDate effectiveFrom) {
        gate.require(p, "PACK_ACTIVATE", ACTIVATE);
        Check.required(id, "packId"); Check.match(approvalRef, Check.REF, "approvalRef"); Check.required(effectiveFrom, "effectiveFrom");
        if (effectiveFrom.isBefore(LocalDate.now()) || effectiveFrom.isAfter(LocalDate.now().plusDays(366))) throw new IllegalArgumentException("Invalid effectiveFrom");
        UUID t = p.scope().tenantId();
        PackView v = pack(p, id);
        if (v.state().equals("ACTIVE")) return v;
        if (!v.state().equals("AUTHORITY_APPROVED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.environment().equals("SYNTHETIC") && productionTenant(t)) throw gate.reject(p, "PACK_ACTIVATE", "pk_pack", id.toString(), PURPOSE_NAME, "SYNTHETIC_PACK_NOT_ALLOWED_IN_PRODUCTION");
        checkReferences(p, "PACK_ACTIVATE", id.toString(), v.casePolicyId(), v.workflowDefId(), v.formId(), v.valueSetReleaseId());
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, t + ":" + v.programmeRef());
        for (UUID other : db.queryForList("select k.pack_id from pk_pack k where k.tenant_id=? and k.programme_ref=? and k.pack_id<>? and " + STATE + "='ACTIVE'", UUID.class, t, v.programmeRef(), id)) {
            PackView prev = pack(p, other);
            if (!effectiveFrom.isAfter(prev.effectiveFrom())) throw gate.reject(p, "PACK_ACTIVATE", "pk_pack", id.toString(), PURPOSE_NAME, "EFFECTIVE_DATE_NOT_AFTER_ACTIVE");
            event(p, other, "RETIRED", approvalRef, null, effectiveFrom, id);
            audit.record(p, "PACK_RETIRE", "pk_pack", other.toString(), PURPOSE_NAME, "SUPERSEDED");
        }
        event(p, id, "ACTIVE", approvalRef, effectiveFrom, null, null);
        audit.record(p, "PACK_ACTIVATE", "pk_pack", id.toString(), PURPOSE_NAME, "ACTIVE");
        return pack(p, id);
    }

    @Transactional
    public PackView retire(Principal p, UUID id, String approvalRef, LocalDate effectiveTo) {
        gate.require(p, "PACK_RETIRE", RETIRE);
        Check.required(id, "packId"); Check.match(approvalRef, Check.REF, "approvalRef");
        LocalDate to = effectiveTo == null ? LocalDate.now() : effectiveTo;
        PackView v = pack(p, id);
        if (v.state().equals("RETIRED")) return v;
        if (!v.state().equals("ACTIVE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (to.isBefore(v.effectiveFrom())) throw gate.reject(p, "PACK_RETIRE", "pk_pack", id.toString(), PURPOSE_NAME, "RETIREMENT_BEFORE_EFFECTIVE_DATE");
        event(p, id, "RETIRED", approvalRef, null, to, null);
        audit.record(p, "PACK_RETIRE", "pk_pack", id.toString(), PURPOSE_NAME, "RETIRED");
        return pack(p, id);
    }

    /** The pack in force for a programme on a date, from the recorded activation and retirement events. Null when none was in force. */
    @Transactional(readOnly = true)
    public ActiveAt activeAt(Principal p, String programmeRef, LocalDate date) {
        gate.require(p, "PACK_ACTIVE_AT", READ);
        return new ActiveAt(programmeRef, date, activePackFor(p, programmeRef, date));
    }

    /** The pack in force for a programme on a date, for in-process composition by programme modules. The caller enforces its own authorisation. Null when none. */
    @Transactional(readOnly = true)
    public PackView activePackFor(Principal p, String programmeRef, LocalDate date) {
        Check.match(programmeRef, Check.CODE, "programmeRef"); Check.required(date, "date");
        java.sql.Date d = java.sql.Date.valueOf(date);
        var rows = db.queryForList("select a.pack_id from pk_pack_event a join pk_pack k on k.tenant_id=a.tenant_id and k.pack_id=a.pack_id where a.tenant_id=? and k.programme_ref=? and a.state='ACTIVE' and a.effective_from<=?"
            + " and not exists (select 1 from pk_pack_event r where r.tenant_id=a.tenant_id and r.pack_id=a.pack_id and r.state='RETIRED' and r.effective_to<=?) order by a.effective_from desc, a.seq desc limit 1", UUID.class, p.scope().tenantId(), programmeRef, d, d);
        return rows.isEmpty() ? null : pack(p, rows.getFirst());
    }

    /** The approved or published governed pieces a pack may reference, so the people drafting packs can choose them without holding the owning modules' roles. */
    @Transactional(readOnly = true)
    public References references(Principal p) {
        gate.require(p, "PACK_REFERENCES", READ);
        UUID t = p.scope().tenantId();
        var policies = db.query("select c.policy_id,c.disease_code,c.code_system,c.code_version from case_policy c where c.tenant_id=? and exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED')"
            + " and not exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='REJECTED') order by c.proposed_at desc limit 200",
            (rs, i) -> new RefItem(rs.getObject(1, UUID.class), rs.getString(2) + " (" + rs.getString(3) + " " + rs.getString(4) + ")"), t);
        var workflows = db.query("select d.def_id,d.workflow_key,d.version from wf_definition d where d.tenant_id=? and (select e.state from wf_definition_event e where e.tenant_id=d.tenant_id and e.def_id=d.def_id order by e.seq desc limit 1)='APPROVED' order by d.created_at desc limit 200",
            (rs, i) -> new RefItem(rs.getObject(1, UUID.class), rs.getString(2) + " v" + rs.getInt(3)), t);
        var forms = db.query("select d.form_id,d.form_key,d.version from fm_form d where d.tenant_id=? and (select e.state from fm_form_event e where e.tenant_id=d.tenant_id and e.form_id=d.form_id order by e.seq desc limit 1)='APPROVED' order by d.created_at desc limit 200",
            (rs, i) -> new RefItem(rs.getObject(1, UUID.class), rs.getString(2) + " v" + rs.getInt(3)), t);
        var valueSets = db.query("select r.release_id,r.system_uri,r.version from terminology_release r where r.tenant_id=? and r.release_id=(select a.release_id from terminology_active a where a.tenant_id=r.tenant_id and a.system_uri=r.system_uri order by a.seq desc limit 1) order by r.imported_at desc limit 200",
            (rs, i) -> new RefItem(rs.getObject(1, UUID.class), rs.getString(2) + " " + rs.getString(3)), t);
        return new References(policies, workflows, forms, valueSets);
    }

    @Transactional(readOnly = true)
    public PackView detail(Principal p, UUID id) { gate.require(p, "PACK_READ", READ); return pack(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads packsPage. */
    @Transactional(readOnly = true)
    public List<PackView> packs(Principal p) { return Keyset.all((c, n) -> packsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<PackView> packsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "PACK_LIST", READ);
        return Keyset.ofIds(db, "pk_pack", "pack_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> pack(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "PACK_REPORT", READ);
        // The report covers every pack of the tenant: an active pack older than the newest 200 must still be counted and listed (the 200 cap applies to the list page only).
        var all = db.queryForList("select pack_id from pk_pack where tenant_id=? order by created_at desc", UUID.class, p.scope().tenantId()).stream().map(i -> pack(p, i)).toList();
        Map<String, Long> byState = new TreeMap<>(); List<ActiveRow> active = new ArrayList<>(); List<ApprovalRow> approvals = new ArrayList<>();
        for (PackView v : all) {
            byState.merge(v.state(), 1L, Long::sum);
            if (v.state().equals("ACTIVE")) active.add(new ActiveRow(v.programmeRef(), v.packId(), v.versionLabel(), v.environment(), v.effectiveFrom()));
            if (v.clinicalSigner() != null) approvals.add(new ApprovalRow(v.packId(), v.programmeRef(), v.versionLabel(), v.clinicalSigner(), v.authorityApprover(), v.approvalRef()));
        }
        Long runs = db.queryForObject("select count(*) from pk_fixture_run where tenant_id=?", Long.class, p.scope().tenantId());
        Long bad = db.queryForObject("select count(*) from pk_fixture_run where tenant_id=? and not passed", Long.class, p.scope().tenantId());
        return new Report(all.size(), byState, active, approvals, runs == null ? 0 : runs, bad == null ? 0 : bad);
    }
}
