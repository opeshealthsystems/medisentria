package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.exchange.ExchangeTransport;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure.Figure;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-18 reporting and export engine. Invariants: aggregate only (a patient-level request is refused); a missing figure is never zero and small counts are withheld
 * (Disclosure); the snapshot is reproducible from its stored figures, source watermarks and definition hash; approval is by someone other than the creator with step-up;
 * an HTTP success is only "sent" until a receipt is reconciled; a correction is a new revision superseding the old, never an edit. The route is a labelled TEST transport.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ExportService {
    static final Set<String> PURPOSE = Set.of("report_export");
    public static final Gate.Requirement CREATE = Gate.Requirement.of(Set.of("analyst"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("report_reviewer"), PURPOSE, true);
    public static final Gate.Requirement SEND = Gate.Requirement.of(Set.of("analyst"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("analyst", "report_reviewer"), PURPOSE, false);

    public record ExportView(UUID exportId, String period, String recipientRef, String indicatorSet, String definitionHash, int revision, UUID supersedes, String state, String createdBy, boolean superseded,
                             List<DashboardService.FigureView> figures, List<DashboardService.FeedView> feeds, int attempts) {}
    public record Report(long drafts, long approved, long sent, long reconciled, long sendFailed, long rejected, long supersededRevisions, Map<String, Long> byRecipient) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final Indicators indicators;
    private final List<ExchangeTransport> transports;
    public ExportService(JdbcTemplate db, Gate gate, AuditService audit, Indicators indicators, List<ExchangeTransport> transports) { this.db = db; this.gate = gate; this.audit = audit; this.indicators = indicators; this.transports = transports; }

    public static String sha256(String s) { try { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); return b.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }
    /** The indicator definition the figures were computed under: the ordered key list plus disclosure policy, so the same hash means the same computation. */
    static String definitionHash(int threshold) { return sha256(String.join(",", Indicators.KEYS) + "|threshold=" + threshold + "|groups=" + Disclosure.GROUPS); }

    private static final String STATE = "coalesce((select e.state from ex_export_event e where e.tenant_id=x.tenant_id and e.export_id=x.export_id order by e.seq desc limit 1),'DRAFT')";

    private ExportView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var h = db.query("select x.period,x.recipient_ref,x.indicator_set,x.definition_hash,x.revision,x.supersedes,x.created_by," + STATE + " as st,"
            + "exists(select 1 from ex_export y where y.tenant_id=x.tenant_id and y.supersedes=x.export_id) as sup,(select count(*) from ex_attempt a where a.tenant_id=x.tenant_id and a.export_id=x.export_id) as n from ex_export x where x.tenant_id=? and x.export_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getString("st"), rs.getBoolean("sup"), rs.getInt("n") }, t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = h.getFirst();
        var feeds = db.query("select source,last_received,freshness from ex_export_source where tenant_id=? and export_id=? order by source", (rs, i) -> new DashboardService.FeedView(rs.getString(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), rs.getString(3)), t, id);
        Map<String, String> fresh = new HashMap<>(); feeds.forEach(f -> fresh.put(f.source(), f.freshness()));
        var figs = db.query("select indicator_key,figure_value,status from ex_export_figure where tenant_id=? and export_id=? order by indicator_key",
            (rs, i) -> new DashboardService.FigureView(rs.getString(1), (Long) rs.getObject(2), rs.getString(3), rs.getString(1).substring(0, rs.getString(1).indexOf('_')), fresh.get(rs.getString(1).substring(0, rs.getString(1).indexOf('_')))), t, id);
        return new ExportView(id, (String) r[0], (String) r[1], (String) r[2], (String) r[3], (Integer) r[4], (UUID) r[5], (String) r[7], (String) r[6], (Boolean) r[8], figs, feeds, (Integer) r[9]);
    }

    /** Computes a reproducible aggregate snapshot. level must be AGGREGATE: there is no patient-level export. A repeat for the same recipient and period is a new revision. */
    @Transactional
    public ExportView create(Principal p, UUID id, String level, String period, String recipientRef, boolean asRevision) {
        gate.require(p, "EXPORT_CREATE", CREATE);
        Check.required(id, "exportId"); Check.match(period, java.util.regex.Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])"), "period"); Check.match(recipientRef, Check.REF, "recipientRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select period,recipient_ref from ex_export where tenant_id=? and export_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, t, id);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(period) && prior.getFirst()[1].equals(recipientRef)) return view(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!"AGGREGATE".equals(level)) throw gate.reject(p, "EXPORT_CREATE", "ex_export", id.toString(), "report_export", "PATIENT_LEVEL_EXPORT_NOT_ALLOWED");
        var last = db.query("select export_id,revision from ex_export x where tenant_id=? and recipient_ref=? and period=? and not exists(select 1 from ex_export y where y.tenant_id=x.tenant_id and y.supersedes=x.export_id)", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getInt(2) }, t, recipientRef, period);
        UUID supersedes = null; int revision = 1;
        if (!last.isEmpty()) {
            if (!asRevision) throw gate.reject(p, "EXPORT_CREATE", "ex_export", id.toString(), "report_export", "REVISION_REQUIRED_FOR_EXISTING_PERIOD");
            supersedes = (UUID) last.getFirst()[0]; revision = (Integer) last.getFirst()[1] + 1;
        } else if (asRevision) throw gate.reject(p, "EXPORT_CREATE", "ex_export", id.toString(), "report_export", "NOTHING_TO_REVISE");
        Instant now = Instant.now();
        var wm = indicators.watermarks(p);
        List<DashboardService.FeedView> feeds = wm.entrySet().stream().map(e -> new DashboardService.FeedView(e.getKey(), e.getValue(), Disclosure.freshness(e.getValue(), now, Settings.feedStaleAfter(db, t)))).toList();
        int threshold = Settings.smallCountThreshold(db, t);
        List<Figure> figs = Disclosure.apply(indicators.current(p), threshold);
        db.update("insert into ex_export(tenant_id,export_id,period,recipient_ref,indicator_set,definition_hash,revision,supersedes,created_by) values (?,?,?,?,'national-v1',?,?,?,?)", t, id, period, recipientRef, definitionHash(threshold), revision, supersedes, p.actor());
        for (Figure f : figs) db.update("insert into ex_export_figure(tenant_id,export_id,indicator_key,figure_value,status) values (?,?,?,?,?)", t, id, f.key(), f.value(), f.status());
        for (var f : feeds) db.update("insert into ex_export_source(tenant_id,export_id,source,last_received,freshness) values (?,?,?,?,?)", t, id, f.source(), f.lastReceived() == null ? null : Timestamp.from(f.lastReceived()), f.freshness());
        audit.record(p, "EXPORT_CREATE", "ex_export", id.toString(), "report_export", "revision=" + revision);
        return view(p, id);
    }

    @Transactional
    public ExportView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "EXPORT_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        ExportView x = view(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (x.state().equals(target)) return x;
        if (!x.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + x.state());
        if (x.superseded()) throw gate.reject(p, "EXPORT_DECIDE", "ex_export", id.toString(), "report_export", "REVISION_SUPERSEDED");
        if (p.actor().equals(x.createdBy())) throw gate.reject(p, "EXPORT_DECIDE", "ex_export", id.toString(), "report_export", "SELF_REVIEW_EXPORT");
        if (target.equals("APPROVED")) requireStillHidden(p, "EXPORT_DECIDE", id);
        db.update("insert into ex_export_event(tenant_id,export_id,state,reference,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "EXPORT_DECIDE", "ex_export", id.toString(), "report_export", target);
        return view(p, id);
    }

    /** A figure computed before the small-count threshold was raised must not leave under the old one: a new revision is needed. */
    private void requireStillHidden(Principal p, String action, UUID id) {
        UUID t = p.scope().tenantId();
        if (db.queryForObject("select count(*) from ex_export_figure where tenant_id=? and export_id=? and figure_value>0 and figure_value<?", Long.class, t, id, Settings.smallCountThreshold(db, t)) > 0)
            throw gate.reject(p, action, "ex_export", id.toString(), "report_export", "SMALL_COUNT_THRESHOLD_RAISED");
    }

    /** Sends an approved export once per attempt id. The HTTP result only says the receiver accepted the transfer. */
    @Transactional
    public ExportView send(Principal p, UUID id, UUID attemptId) {
        gate.require(p, "EXPORT_SEND", SEND);
        Check.required(attemptId, "attemptId");
        UUID t = p.scope().tenantId();
        ExportView x = view(p, id);
        var prior = db.queryForList("select export_id from ex_attempt where tenant_id=? and attempt_id=?", UUID.class, t, attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(id)) return x; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Set.of("SENT", "RECONCILED").contains(x.state())) return x;
        if (!Set.of("APPROVED", "SEND_FAILED").contains(x.state())) throw gate.reject(p, "EXPORT_SEND", "ex_export", id.toString(), "report_export", "NOT_APPROVED_FOR_SENDING");
        if (x.superseded()) throw gate.reject(p, "EXPORT_SEND", "ex_export", id.toString(), "report_export", "REVISION_SUPERSEDED");
        requireStillHidden(p, "EXPORT_SEND", id);
        var transport = transports.stream().filter(tr -> tr.supports(x.recipientRef())).findFirst().orElseThrow(() -> gate.reject(p, "EXPORT_SEND", "ex_export", id.toString(), "report_export", "UNKNOWN_DESTINATION"));
        int status = transport.send(x.recipientRef(), "report_export", "v1", x.period() + ":" + x.definitionHash(), x.definitionHash());
        db.update("insert into ex_attempt(tenant_id,attempt_id,export_id,http_status) values (?,?,?,?)", t, attemptId, id, status);
        db.update("insert into ex_export_event(tenant_id,export_id,state,reference,actor) values (?,?,?,?,?)", t, id, status >= 200 && status < 300 ? "SENT" : "SEND_FAILED", "status:" + status, p.actor());
        audit.record(p, "EXPORT_SEND", "ex_export", id.toString(), "report_export", "status=" + status);
        return view(p, id);
    }

    /** The receiver's receipt reference. Only after this is the export treated as received. */
    @Transactional
    public ExportView reconcile(Principal p, UUID id, String receiptRef) {
        gate.require(p, "EXPORT_RECONCILE", SEND);
        Check.match(receiptRef, Check.REF, "receiptRef");
        ExportView x = view(p, id);
        if (x.state().equals("RECONCILED")) return x;
        if (!x.state().equals("SENT")) throw gate.reject(p, "EXPORT_RECONCILE", "ex_export", id.toString(), "report_export", "NOTHING_TO_RECONCILE");
        db.update("insert into ex_export_event(tenant_id,export_id,state,reference,actor) values (?,?,'RECONCILED',?,?)", p.scope().tenantId(), id, receiptRef, p.actor());
        audit.record(p, "EXPORT_RECONCILE", "ex_export", id.toString(), "report_export", "RECONCILED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public ExportView detail(Principal p, UUID id) { gate.require(p, "EXPORT_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<ExportView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ExportView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "EXPORT_LIST", READ);
        return Keyset.ofIds(db, "ex_export", "export_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> view(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "EXPORT_REPORT", READ);
        Map<String, Long> by = new TreeMap<>(), n = new HashMap<>(); long[] superseded = new long[1];
        // One grouped statement: a replaced revision is counted as replaced only.
        db.query("select x.recipient_ref,coalesce(e.state,'DRAFT'),y.supersedes is not null,count(*) from ex_export x"
            + " left join (select distinct on (export_id) export_id,state from ex_export_event where tenant_id=? order by export_id,seq desc) e on e.export_id=x.export_id"
            + " left join (select distinct supersedes from ex_export where tenant_id=? and supersedes is not null) y on y.supersedes=x.export_id where x.tenant_id=? group by 1,2,3", rs -> {
                if (rs.getBoolean(3)) { superseded[0] += rs.getLong(4); return; }
                by.merge(rs.getString(1), rs.getLong(4), Long::sum); n.merge(rs.getString(2), rs.getLong(4), Long::sum);
            }, p.scope().tenantId(), p.scope().tenantId(), p.scope().tenantId());
        java.util.function.ToLongFunction<String> of = s -> n.getOrDefault(s, 0L);
        return new Report(of.applyAsLong("DRAFT"), of.applyAsLong("APPROVED"), of.applyAsLong("SENT"), of.applyAsLong("RECONCILED"), of.applyAsLong("SEND_FAILED"), of.applyAsLong("REJECTED"), superseded[0], by);
    }
}
