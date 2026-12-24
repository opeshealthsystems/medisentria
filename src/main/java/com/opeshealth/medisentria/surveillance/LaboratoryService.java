package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-09 laboratory surveillance. Invariants: a received result version is not evidence until a different lab verifier verifies it; the effective result for a specimen and test is the latest VERIFIED
 * source version, so a verified amendment (for example a negative) replaces an earlier effective positive; an unverified, rejected or superseded result cannot be linked to an episode and never confirms a case;
 * positivity uses only verified effective results and shows no figure (null, never zero) unless the denominator was approved by someone other than its author. All tables are append-only.
 * Test codes are validated against the tenant's active published terminology release for the result's code system when one exists;
 * systems with no published release are still checked for form only (gap).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class LaboratoryService {
    static final Set<String> PURPOSE = Set.of("laboratory_surveillance");
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("surveillance_officer"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("lab_verifier"), PURPOSE, true);
    public static final Gate.Requirement LINK = Gate.Requirement.of(Set.of("surveillance_officer"), PURPOSE, false);
    public static final Gate.Requirement DENOMINATOR_PROPOSE = Gate.Requirement.of(Set.of("surveillance_officer"), PURPOSE, false);
    public static final Gate.Requirement DENOMINATOR_DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("lab_verifier", "surveillance_officer", "government_reviewer"), PURPOSE, false);
    private static final Pattern URI = Pattern.compile("(https?://|urn:)[A-Za-z0-9_.:/#?=&%-]{1,190}");
    private static final Pattern PERIOD = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");

    public record ReceiveCommand(UUID resultId, String specimenRef, String testCode, String systemUri, String methodCode, String resultValue, String interpretation, String resultKind, int sourceVersion) {}
    public record ResultView(UUID resultId, String specimenRef, String testCode, String systemUri, String methodCode, String resultValue, String interpretation, String resultKind, int sourceVersion,
                             String state, String reasonCode, boolean effective, boolean confirmsCase, Integer supersededByVersion, UUID episodeId, boolean linkStillConfirms, String receivedBy, String verifiedBy, Instant receivedAt, Instant verifiedAt) {}
    public record DenominatorView(UUID denominatorId, String testCode, String period, int testsPerformed, String basisRef, String state, String proposedBy) {}
    public record PositivityRow(String testCode, String period, long verifiedEffective, long positive, long negative, long indeterminate, long pendingVerification, long corrected, Integer denominator, BigDecimal positivityPercent, String note) {}
    public record Report(String period, List<PositivityRow> rows) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    private final CaseSuggestionService suggestions;
    public LaboratoryService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes, CaseSuggestionService suggestions) { this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; this.suggestions = suggestions; }

    private static final String VERIFIED = "exists(select 1 from lab_result_event v where v.tenant_id=r.tenant_id and v.result_id=r.result_id and v.state='VERIFIED')";
    /** The latest verified version for the specimen and test is the effective one. */
    /** Package-visible so consuming surveillance services (MS-22) apply the same effectiveness rule in SQL; expects the lab_result alias {@code r}. */
    static final String EFFECTIVE = VERIFIED + " and not exists(select 1 from lab_result_withdrawal w where w.tenant_id=r.tenant_id and w.result_id=r.result_id) and not exists(select 1 from lab_result r2 join lab_result_event v2 on v2.tenant_id=r2.tenant_id and v2.result_id=r2.result_id and v2.state='VERIFIED'"
        + " where r2.tenant_id=r.tenant_id and r2.specimen_ref=r.specimen_ref and r2.test_code=r.test_code and r2.source_version>r.source_version)";
    /** Package-visible with MAP so the case evidence check reads results the same way. */
    static final String SELECT = "select r.result_id,r.specimen_ref,r.test_code,r.system_uri,r.method_code,r.result_value,r.interpretation,r.result_kind,r.source_version,r.received_by,r.received_at,"
        + "(select v.state from lab_result_event v where v.tenant_id=r.tenant_id and v.result_id=r.result_id) as st,(select v.reason_code from lab_result_event v where v.tenant_id=r.tenant_id and v.result_id=r.result_id) as rc,"
        + "(select v.actor from lab_result_event v where v.tenant_id=r.tenant_id and v.result_id=r.result_id) as va,(select v.occurred_at from lab_result_event v where v.tenant_id=r.tenant_id and v.result_id=r.result_id) as vt,"
        + "(" + EFFECTIVE + ") as eff,(select min(r3.source_version) from lab_result r3 join lab_result_event v3 on v3.tenant_id=r3.tenant_id and v3.result_id=r3.result_id and v3.state='VERIFIED'"
        + " where r3.tenant_id=r.tenant_id and r3.specimen_ref=r.specimen_ref and r3.test_code=r.test_code and r3.source_version>r.source_version) as sup,"
        + "(select w.reason_code from lab_result_withdrawal w where w.tenant_id=r.tenant_id and w.result_id=r.result_id) as wd,"
        + "(select l.episode_id from lab_episode_link l where l.tenant_id=r.tenant_id and l.result_id=r.result_id) as ep from lab_result r ";

    static final org.springframework.jdbc.core.RowMapper<ResultView> MAP = (rs, i) -> {
        String st = rs.getString("st"), wd = rs.getString("wd"); boolean eff = rs.getBoolean("eff"); String interp = rs.getString("interpretation");
        String state = st == null ? "UNVERIFIED" : st.equals("REJECTED") ? "REJECTED" : wd != null ? "WITHDRAWN" : eff ? "VERIFIED" : "SUPERSEDED";
        boolean confirms = eff && interp.equals("POSITIVE");
        Object sup = rs.getObject("sup");
        return new ResultView(rs.getObject("result_id", UUID.class), rs.getString("specimen_ref"), rs.getString("test_code"), rs.getString("system_uri"), rs.getString("method_code"), rs.getString("result_value"), interp,
            rs.getString("result_kind"), rs.getInt("source_version"), state, wd != null ? wd : rs.getString("rc"), eff, confirms, sup == null ? null : ((Number) sup).intValue(), rs.getObject("ep", UUID.class), rs.getObject("ep") != null && confirms,
            rs.getString("received_by"), rs.getString("va"), rs.getTimestamp("received_at").toInstant(), rs.getTimestamp("vt") == null ? null : rs.getTimestamp("vt").toInstant());
    };

    private ResultView result(Principal p, UUID id) {
        var r = db.query(SELECT + "where r.tenant_id=? and r.result_id=?", MAP, p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** For consuming surveillance modules (MS-22): the result as stored, for the caller's tenant. The caller has already passed its own gate. Not found for another tenant. */
    public ResultView resultForSurveillance(Principal p, UUID id) { Check.required(id, "resultId"); return result(p, id); }

    /** Receives a FINAL (first) or AMENDED (later source version) result. It stays UNVERIFIED until a lab verifier acts. */
    @Transactional
    public ResultView receive(Principal p, ReceiveCommand c) {
        gate.require(p, "LAB_RESULT_RECEIVE", RECEIVE);
        Check.required(c, "command"); Check.required(c.resultId(), "resultId");
        Check.match(c.specimenRef(), Check.REF, "specimenRef"); Check.match(c.testCode(), Check.CODE, "testCode"); Check.match(c.systemUri(), URI, "systemUri"); Check.match(c.methodCode(), Check.CODE, "methodCode");
        Check.text(c.resultValue(), 200, "resultValue"); Check.in(c.interpretation(), Set.of("POSITIVE", "NEGATIVE", "INDETERMINATE"), "interpretation"); Check.in(c.resultKind(), Set.of("FINAL", "AMENDED"), "resultKind");
        if (c.sourceVersion() < 1 || c.sourceVersion() > 10000) throw new IllegalArgumentException("Invalid sourceVersion");
        UUID t = p.scope().tenantId();
        var prior = db.query(SELECT + "where r.tenant_id=? and r.result_id=?", MAP, t, c.resultId());
        if (!prior.isEmpty()) {
            ResultView o = prior.getFirst();
            if (o.specimenRef().equals(c.specimenRef()) && o.testCode().equals(c.testCode()) && o.systemUri().equals(c.systemUri()) && o.methodCode().equals(c.methodCode()) && o.resultValue().equals(c.resultValue().trim())
                && o.interpretation().equals(c.interpretation()) && o.resultKind().equals(c.resultKind()) && o.sourceVersion() == c.sourceVersion()) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        var active = db.queryForList("select release_id from terminology_active where tenant_id=? and system_uri=? order by seq desc limit 1", UUID.class, t, c.systemUri());
        if (!active.isEmpty() && db.queryForList("select 1 from terminology_code where tenant_id=? and release_id=? and code=? limit 1", Integer.class, t, active.getFirst(), c.testCode()).isEmpty())
            throw gate.reject(p, "LAB_RESULT_RECEIVE", "lab_result", c.resultId().toString(), "laboratory_surveillance", "CODE_NOT_IN_PUBLISHED_RELEASE");
        if (!db.queryForList("select 1 from lab_result where tenant_id=? and specimen_ref=? and test_code=? and source_version=?", Integer.class, t, c.specimenRef(), c.testCode(), c.sourceVersion()).isEmpty()) throw new FoundationExceptions.Conflict("RESULT_VERSION_EXISTS");
        Integer latest = db.queryForObject("select max(source_version) from lab_result where tenant_id=? and specimen_ref=? and test_code=?", Integer.class, t, c.specimenRef(), c.testCode());
        if (c.resultKind().equals("FINAL") && latest != null) throw new FoundationExceptions.Conflict("FINAL_RESULT_EXISTS_USE_AMENDED");
        if (c.resultKind().equals("AMENDED") && (latest == null || c.sourceVersion() <= latest)) throw new FoundationExceptions.Conflict(latest == null ? "NO_RESULT_TO_AMEND" : "SOURCE_VERSION_NOT_NEWER");
        db.update("insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by,facility_id) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.resultId(), c.specimenRef(), c.testCode(), c.systemUri(), c.methodCode(), c.resultValue().trim(), c.interpretation(), c.resultKind(), c.sourceVersion(), p.actor(), p.scope().facilityId());
        audit.record(p, "LAB_RESULT_RECEIVE", "lab_result", c.resultId().toString(), "laboratory_surveillance", c.resultKind());
        return result(p, c.resultId());
    }

    /** A lab verifier other than the receiver verifies or rejects a result. Verifying an amendment makes it the effective result and recomputes everything derived from the older version. */
    @Transactional
    public ResultView verify(Principal p, UUID resultId, String decision, String reasonCode) {
        gate.require(p, "LAB_RESULT_VERIFY", VERIFY);
        Check.in(decision, Set.of("VERIFY", "REJECT"), "decision");
        if (decision.equals("REJECT")) Check.match(reasonCode, Check.CODE, "reasonCode");
        ResultView r = result(p, resultId);
        String target = decision.equals("VERIFY") ? "VERIFIED" : "REJECTED";
        if (!r.state().equals("UNVERIFIED")) {
            boolean same = target.equals("VERIFIED") ? (r.state().equals("VERIFIED") || r.state().equals("SUPERSEDED") || r.state().equals("WITHDRAWN")) : r.state().equals("REJECTED");
            if (same) return r;
            throw new FoundationExceptions.Conflict("INVALID_STATE_" + r.state());
        }
        if (p.actor().equals(r.receivedBy())) throw gate.reject(p, "LAB_RESULT_VERIFY", "lab_result", resultId.toString(), "laboratory_surveillance", "SELF_VERIFICATION");
        db.update("insert into lab_result_event(tenant_id,result_id,state,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), resultId, target, decision.equals("REJECT") ? reasonCode : null, p.actor());
        audit.record(p, "LAB_RESULT_VERIFY", "lab_result", resultId.toString(), "laboratory_surveillance", target);
        if (target.equals("VERIFIED")) suggestions.onVerified(p, resultId);
        return result(p, resultId);
    }

    /** The laboratory takes back the verified result in force. It stops being evidence at once; cases that rest on it ask for review, and nothing about them is changed here. */
    @Transactional
    public ResultView withdraw(Principal p, UUID resultId, String reasonCode) {
        gate.require(p, "LAB_RESULT_WITHDRAW", VERIFY);
        Check.required(resultId, "resultId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        ResultView r = result(p, resultId);
        if (r.state().equals("WITHDRAWN")) { if (reasonCode.equals(r.reasonCode())) return r; throw new FoundationExceptions.Conflict("INVALID_STATE_WITHDRAWN"); }
        if (!r.state().equals("VERIFIED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + r.state());
        db.update("insert into lab_result_withdrawal(tenant_id,result_id,reason_code,actor) values (?,?,?,?)", p.scope().tenantId(), resultId, reasonCode, p.actor());
        audit.record(p, "LAB_RESULT_WITHDRAW", "lab_result", resultId.toString(), "laboratory_surveillance", "WITHDRAWN");
        return result(p, resultId);
    }

    /** Links the effective verified result to an episode (MS-05). An unverified, rejected or superseded result is refused: it cannot confirm a case. */
    @Transactional
    public ResultView link(Principal p, UUID resultId, UUID episodeId) {
        gate.require(p, "LAB_RESULT_LINK", LINK);
        Check.required(resultId, "resultId"); Check.required(episodeId, "episodeId");
        ResultView r = result(p, resultId);
        if (r.episodeId() != null) { if (r.episodeId().equals(episodeId)) return r; throw new FoundationExceptions.Conflict("ALREADY_LINKED"); }
        episodes.episodeFor(p, episodeId); // another tenant's or unknown episode: not found
        if (r.state().equals("WITHDRAWN")) throw gate.reject(p, "LAB_RESULT_LINK", "lab_result", resultId.toString(), "laboratory_surveillance", "RESULT_WITHDRAWN");
        if (r.state().equals("SUPERSEDED")) throw gate.reject(p, "LAB_RESULT_LINK", "lab_result", resultId.toString(), "laboratory_surveillance", "RESULT_SUPERSEDED");
        if (!r.state().equals("VERIFIED")) throw gate.reject(p, "LAB_RESULT_LINK", "lab_result", resultId.toString(), "laboratory_surveillance", "UNVERIFIED_RESULT_CANNOT_CONFIRM");
        db.update("insert into lab_episode_link(tenant_id,result_id,episode_id,actor) values (?,?,?,?)", p.scope().tenantId(), resultId, episodeId, p.actor());
        audit.record(p, "LAB_RESULT_LINK", "lab_result", resultId.toString(), "laboratory_surveillance", "LINKED");
        return result(p, resultId);
    }

    private DenominatorView denominator(Principal p, UUID id) {
        var r = db.query("select d.test_code,d.period,d.tests_performed,d.basis_ref,d.proposed_by,coalesce((select e.state from lab_denominator_event e where e.tenant_id=d.tenant_id and e.denominator_id=d.denominator_id),'PROPOSED') from lab_denominator d where d.tenant_id=? and d.denominator_id=?",
            (rs, i) -> new DenominatorView(id, rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(6), rs.getString(5)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public DenominatorView proposeDenominator(Principal p, UUID id, String testCode, String period, int testsPerformed, String basisRef) {
        gate.require(p, "LAB_DENOMINATOR_PROPOSE", DENOMINATOR_PROPOSE);
        Check.required(id, "denominatorId"); Check.match(testCode, Check.CODE, "testCode"); Check.match(period, PERIOD, "period"); Check.match(basisRef, Check.REF, "basisRef");
        if (testsPerformed < 1) throw new IllegalArgumentException("Invalid testsPerformed");
        var prior = db.query("select test_code,period,tests_performed,basis_ref from lab_denominator where tenant_id=? and denominator_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getString(2).trim(), rs.getInt(3), rs.getString(4) }, p.scope().tenantId(), id);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(testCode) && o[1].equals(period) && o[2].equals(testsPerformed) && o[3].equals(basisRef)) return denominator(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from lab_denominator where tenant_id=? and test_code=? and period=?", Integer.class, p.scope().tenantId(), testCode, period).isEmpty()) throw new FoundationExceptions.Conflict("DENOMINATOR_EXISTS");
        db.update("insert into lab_denominator(tenant_id,denominator_id,test_code,period,tests_performed,basis_ref,proposed_by) values (?,?,?,?,?,?,?)", p.scope().tenantId(), id, testCode, period, testsPerformed, basisRef, p.actor());
        audit.record(p, "LAB_DENOMINATOR_PROPOSE", "lab_denominator", id.toString(), "laboratory_surveillance", "PROPOSED");
        return denominator(p, id);
    }

    @Transactional
    public DenominatorView decideDenominator(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "LAB_DENOMINATOR_DECIDE", DENOMINATOR_DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        DenominatorView d = denominator(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (d.state().equals(target)) return d;
        if (!d.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + d.state());
        if (p.actor().equals(d.proposedBy())) throw gate.reject(p, "LAB_DENOMINATOR_DECIDE", "lab_denominator", id.toString(), "laboratory_surveillance", "SELF_REVIEW_DENOMINATOR");
        db.update("insert into lab_denominator_event(tenant_id,denominator_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "LAB_DENOMINATOR_DECIDE", "lab_denominator", id.toString(), "laboratory_surveillance", target);
        return denominator(p, id);
    }

    @Transactional(readOnly = true)
    public ResultView detail(Principal p, UUID id) { gate.require(p, "LAB_RESULT_READ", READ); return result(p, id); }

    @Transactional(readOnly = true)
    public List<ResultView> results(Principal p) { return resultsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ResultView> resultsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "LAB_RESULT_LIST", READ);
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "where r.tenant_id=? and " + Keyset.seek("r.received_at", "r.result_id") + Keyset.order("r.received_at", "r.result_id") + "limit ?",
            Keyset.keyed(MAP, "received_at", "result_id"), Keyset.binds(after, size, p.scope().tenantId())), size);
    }

    @Transactional(readOnly = true)
    public List<DenominatorView> denominators(Principal p) { return denominatorsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<DenominatorView> denominatorsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "LAB_DENOMINATOR_LIST", READ);
        return Keyset.ofIds(db, "lab_denominator", "denominator_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> denominator(p, i));
    }

    /** Test positivity for a month (default: the current month), from verified effective results verified in that month. No figure without an approved denominator. */
    @Transactional(readOnly = true)
    public Report report(Principal p, String period) {
        gate.require(p, "LAB_REPORT", READ);
        return com.opeshealth.medisentria.foundation.KeptFigures.read(p, "laboratory" + "|" + period, () -> count(p, period));
    }
    private Report count(Principal p, String period) {
        String per = period == null || period.isBlank() ? YearMonth.now().toString() : Check.match(period, PERIOD, "period");
        UUID t = p.scope().tenantId();
        Map<String, long[]> by = new TreeMap<>(); // positive, negative, indeterminate, pending, corrected
        db.query("select r.test_code,r.interpretation,v.occurred_at from lab_result r join lab_result_event v on v.tenant_id=r.tenant_id and v.result_id=r.result_id and v.state='VERIFIED' where r.tenant_id=? and " + EFFECTIVE
            + " and to_char(v.occurred_at at time zone current_setting('TimeZone'),'YYYY-MM')=?", rs -> {
            long[] a = by.computeIfAbsent(rs.getString(1), k -> new long[5]);
            a[switch (rs.getString(2)) { case "POSITIVE" -> 0; case "NEGATIVE" -> 1; default -> 2; }]++;
        }, t, per);
        db.query("select r.test_code,count(*) from lab_result r where r.tenant_id=? and not exists(select 1 from lab_result_event v where v.tenant_id=r.tenant_id and v.result_id=r.result_id) and to_char(r.received_at at time zone current_setting('TimeZone'),'YYYY-MM')=? group by r.test_code",
            rs -> { by.computeIfAbsent(rs.getString(1), k -> new long[5])[3] = rs.getLong(2); }, t, per);
        db.query("select r.test_code,count(*) from lab_result r where r.tenant_id=? and r.result_kind='AMENDED' and " + VERIFIED + " and to_char(r.received_at at time zone current_setting('TimeZone'),'YYYY-MM')=? group by r.test_code",
            rs -> { by.computeIfAbsent(rs.getString(1), k -> new long[5])[4] = rs.getLong(2); }, t, per);
        Map<String, Integer> approved = new HashMap<>();
        db.query("select d.test_code,d.tests_performed from lab_denominator d join lab_denominator_event e on e.tenant_id=d.tenant_id and e.denominator_id=d.denominator_id and e.state='APPROVED' where d.tenant_id=? and d.period=?",
            rs -> { approved.put(rs.getString(1), rs.getInt(2)); }, t, per);
        for (String code : approved.keySet()) by.computeIfAbsent(code, k -> new long[5]);
        List<PositivityRow> rows = new ArrayList<>();
        by.forEach((code, a) -> {
            long total = a[0] + a[1] + a[2]; Integer den = approved.get(code); BigDecimal pct = null; String note;
            if (den == null) note = "DENOMINATOR_NOT_APPROVED";
            else if (total > den) note = "DENOMINATOR_BELOW_VERIFIED_RESULTS";
            else { pct = BigDecimal.valueOf(100L * a[0]).divide(BigDecimal.valueOf(den), 1, RoundingMode.HALF_UP); note = "APPROVED_DENOMINATOR"; }
            rows.add(new PositivityRow(code, per, total, a[0], a[1], a[2], a[3], a[4], den, pct, note));
        });
        return new Report(per, rows);
    }
}
