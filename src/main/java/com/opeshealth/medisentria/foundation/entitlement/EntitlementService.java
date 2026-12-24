package com.opeshealth.medisentria.foundation.entitlement;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-13 subscription licensing and entitlements (ProductEntitlement). Workflow: select a sponsored or contracted plan, approve the contract and features (a tenant
 * administrator other than the selector, with step-up), activate the scope, then renew, change, record a payment lapse or expire. State (SELECTED, APPROVED, ACTIVE,
 * EXPIRED) is derived from append-only events. Invariants: commercial entitlement is distinct from clinical benefits (benefit codes are refused); urgent and statutory
 * channels are never licensable and are never blocked by an unpaid or expired subscription; the fallback when commercial access is unavailable is STATUTORY_ONLY.
 * Gaps: organisation, plan, sponsor and contract references are opaque; no billing or payment system is connected (payment lapse is a recorded fact, no money moves).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class EntitlementService {
    static final String PURPOSE_NAME = "subscription_licensing";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement ADMIN = Gate.Requirement.of(Set.of("subscription_admin"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("tenant_admin"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("subscription_admin", "tenant_admin"), PURPOSE, false);
    static final Set<String> STATUSES = Set.of("SELECTED", "APPROVED", "ACTIVE", "EXPIRED");
    static final Set<String> KINDS = Set.of("SPONSORED", "CONTRACTED");

    public record EventView(String kind, String ref, String actor, Instant at) {}
    public record EntitlementView(UUID entitlementId, String orgRef, String planRef, String planKind, String sponsorRef, String contractRef, int seats, List<String> features,
        LocalDate validFrom, LocalDate validTo, String status, boolean paymentLapsed, String approvedBy, String decisionRef, String selectedBy, Instant createdAt, List<EventView> timeline) {}
    public record Access(String orgRef, String feature, boolean allowed, String reasonCode, String fallback, UUID entitlementId) {}
    public record Report(long entitlements, long selected, long approved, long active, long expired, long activeTenants, long sponsoredSeats, long contractedSeats,
        long paymentLapsed, long expiringSoon, int expiringDays, LocalDate periodStart, LocalDate periodEnd, String definitionVersion, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public EntitlementService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private record Row(String kind, String decisionRef, String contractRef, LocalDate validTo, Integer seats, String features, String reason, String actor, Instant at) {}
    private static LocalDate date(java.sql.Date d) { return d == null ? null : d.toLocalDate(); }
    private static List<String> split(String s) { return s == null || s.isEmpty() ? List.of() : List.of(s.split(",")); }
    private static String join(Collection<String> f) { return String.join(",", new TreeSet<>(f)); }

    private EntitlementView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var h = db.query("select org_ref,plan_ref,plan_kind,sponsor_ref,contract_ref,seats,features,valid_from,valid_to,selected_by,created_at from sub_entitlement where tenant_id=? and entitlement_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7), date(rs.getDate(8)), date(rs.getDate(9)), rs.getString(10), rs.getTimestamp(11).toInstant() }, t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = h.getFirst();
        var rows = db.query("select kind,decision_ref,contract_ref,valid_to,seats,features,reason_code,actor,occurred_at from sub_event where tenant_id=? and entitlement_id=? order by seq",
            (rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), date(rs.getDate(4)), (Integer) rs.getObject(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant()), t, id);
        String contract = (String) o[4], features = (String) o[6], approvedBy = null, decision = null;
        int seats = (Integer) o[5];
        LocalDate to = (LocalDate) o[8];
        boolean approved = false, active = false, expired = false, lapsed = false;
        List<EventView> timeline = new ArrayList<>();
        timeline.add(new EventView("SELECTED", (String) o[1], (String) o[9], (Instant) o[10]));
        for (Row r : rows) {
            switch (r.kind()) {
                case "APPROVED" -> { approved = true; approvedBy = r.actor(); decision = r.decisionRef(); timeline.add(new EventView(r.kind(), r.decisionRef(), r.actor(), r.at())); }
                case "ACTIVATED" -> { active = true; timeline.add(new EventView(r.kind(), null, r.actor(), r.at())); }
                case "RENEWED" -> { to = r.validTo(); if (r.contractRef() != null) contract = r.contractRef(); timeline.add(new EventView(r.kind(), r.validTo().toString(), r.actor(), r.at())); }
                case "CHANGED" -> { seats = r.seats(); features = r.features(); decision = r.decisionRef(); timeline.add(new EventView(r.kind(), r.decisionRef(), r.actor(), r.at())); }
                case "PAYMENT_LAPSED" -> { lapsed = true; timeline.add(new EventView(r.kind(), r.reason(), r.actor(), r.at())); }
                case "PAYMENT_RESTORED" -> { lapsed = false; timeline.add(new EventView(r.kind(), null, r.actor(), r.at())); }
                default -> { expired = true; timeline.add(new EventView(r.kind(), r.reason(), r.actor(), r.at())); }
            }
        }
        String status = expired ? "EXPIRED" : active ? "ACTIVE" : approved ? "APPROVED" : "SELECTED";
        return new EntitlementView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], contract, seats, split(features), (LocalDate) o[7], to, status, lapsed,
            approvedBy, decision, (String) o[9], (Instant) o[10], List.copyOf(timeline));
    }

    private void insertEvent(UUID t, UUID id, String kind, String decisionRef, String contractRef, LocalDate validTo, Integer seats, String features, String reason, String actor) {
        db.update("insert into sub_event(tenant_id,entitlement_id,kind,decision_ref,contract_ref,valid_to,seats,features,reason_code,actor) values (?,?,?,?,?,?,?,?,?,?)",
            t, id, kind, decisionRef, contractRef, validTo == null ? null : Date.valueOf(validTo), seats, features, reason, actor);
    }

    private RuntimeException reject(Principal p, String action, String ref, String reason) { return gate.reject(p, action, "sub_entitlement", ref, PURPOSE_NAME, reason); }

    private String checkFeatures(Principal p, String action, String ref, List<String> features) {
        Check.required(features, "features");
        if (features.isEmpty() || features.size() > 20) throw new IllegalArgumentException("Invalid features");
        for (String f : features) {
            Check.match(f, Check.CODE, "features");
            String refusal = EntitlementRules.featureRefusal(f);
            if (refusal != null) throw reject(p, action, ref, refusal);
        }
        return join(features);
    }
    private static void checkSeats(int seats) { if (seats < 1 || seats > 1_000_000) throw new IllegalArgumentException("Invalid seats"); }
    private void lockOrg(UUID t, String orgRef) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "sub_org:" + t + ":" + orgRef); }

    /** Selects a sponsored (sponsor reference required) or contracted (contract reference required) plan for an organisation. Commercial features only. */
    @Transactional
    public EntitlementView select(Principal p, UUID id, String orgRef, String planRef, String planKind, String sponsorRef, String contractRef, int seats, List<String> features, LocalDate validFrom, LocalDate validTo) {
        gate.require(p, "ENTITLEMENT_SELECT", ADMIN);
        Check.required(id, "entitlementId"); Check.match(orgRef, Check.REF, "orgRef"); Check.match(planRef, Check.REF, "planRef"); Check.in(planKind, KINDS, "planKind");
        if (sponsorRef != null) Check.match(sponsorRef, Check.REF, "sponsorRef");
        if (contractRef != null) Check.match(contractRef, Check.REF, "contractRef");
        if (planKind.equals("SPONSORED") && sponsorRef == null) throw new IllegalArgumentException("Missing sponsorRef");
        if (planKind.equals("CONTRACTED") && contractRef == null) throw new IllegalArgumentException("Missing contractRef");
        checkSeats(seats); Check.required(validFrom, "validFrom"); Check.required(validTo, "validTo");
        if (validTo.isBefore(validFrom)) throw new IllegalArgumentException("Invalid validTo");
        String f = checkFeatures(p, "ENTITLEMENT_SELECT", id.toString(), features);
        UUID t = p.scope().tenantId();
        var prior = db.query("select org_ref,plan_ref,plan_kind,coalesce(sponsor_ref,''),coalesce(contract_ref,''),seats,features,valid_from,valid_to from sub_entitlement where tenant_id=? and entitlement_id=?",
            (rs, n) -> List.<Object>of(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7), date(rs.getDate(8)), date(rs.getDate(9))), t, id);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(List.<Object>of(orgRef, planRef, planKind, sponsorRef == null ? "" : sponsorRef, contractRef == null ? "" : contractRef, seats, f, validFrom, validTo))) return view(p, id);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.update("insert into sub_entitlement(tenant_id,entitlement_id,org_ref,plan_ref,plan_kind,sponsor_ref,contract_ref,seats,features,valid_from,valid_to,selected_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, id, orgRef, planRef, planKind, sponsorRef, contractRef, seats, f, Date.valueOf(validFrom), Date.valueOf(validTo), p.actor());
        audit.record(p, "ENTITLEMENT_SELECT", "sub_entitlement", id.toString(), PURPOSE_NAME, "SELECTED");
        return view(p, id);
    }

    /** A tenant administrator other than the selector approves the contract and features. Step-up required. */
    @Transactional
    public EntitlementView approve(Principal p, UUID id, String decisionRef) {
        gate.require(p, "ENTITLEMENT_APPROVE", APPROVE);
        Check.match(decisionRef, Check.REF, "decisionRef");
        EntitlementView v = view(p, id);
        if (!v.status().equals("SELECTED")) { if (decisionRef.equals(v.decisionRef()) && p.actor().equals(v.approvedBy())) return v; throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status()); }
        if (p.actor().equals(v.selectedBy())) throw reject(p, "ENTITLEMENT_APPROVE", id.toString(), "APPROVER_IS_SELECTOR");
        insertEvent(p.scope().tenantId(), id, "APPROVED", decisionRef, null, null, null, null, null, p.actor());
        audit.record(p, "ENTITLEMENT_APPROVE", "sub_entitlement", id.toString(), PURPOSE_NAME, "APPROVED");
        return view(p, id);
    }

    /** Activates an approved entitlement. At most one active entitlement per organisation with overlapping validity. */
    @Transactional
    public EntitlementView activate(Principal p, UUID id) {
        gate.require(p, "ENTITLEMENT_ACTIVATE", ADMIN);
        UUID t = p.scope().tenantId();
        EntitlementView v = view(p, id);
        if (v.status().equals("ACTIVE")) return v;
        if (v.status().equals("EXPIRED")) throw new FoundationExceptions.Conflict("INVALID_STATE_EXPIRED");
        if (v.status().equals("SELECTED")) throw reject(p, "ENTITLEMENT_ACTIVATE", id.toString(), "NOT_APPROVED");
        if (v.validTo().isBefore(LocalDate.now())) throw reject(p, "ENTITLEMENT_ACTIVATE", id.toString(), "VALIDITY_ENDED");
        lockOrg(t, v.orgRef());
        var others = db.queryForList("select entitlement_id from sub_entitlement where tenant_id=? and org_ref=? and entitlement_id<>?", UUID.class, t, v.orgRef(), id);
        for (UUID o : others) {
            EntitlementView w = view(p, o);
            if (w.status().equals("ACTIVE") && !w.validTo().isBefore(v.validFrom()) && !v.validTo().isBefore(w.validFrom())) throw new FoundationExceptions.Conflict("ACTIVE_ENTITLEMENT_EXISTS");
        }
        insertEvent(t, id, "ACTIVATED", null, null, null, null, null, null, p.actor());
        audit.record(p, "ENTITLEMENT_ACTIVATE", "sub_entitlement", id.toString(), PURPOSE_NAME, "ACTIVATED");
        return view(p, id);
    }

    /** Extends an active entitlement, optionally under a new contract reference. */
    @Transactional
    public EntitlementView renew(Principal p, UUID id, LocalDate validTo, String contractRef) {
        gate.require(p, "ENTITLEMENT_RENEW", ADMIN);
        Check.required(validTo, "validTo");
        if (contractRef != null) Check.match(contractRef, Check.REF, "contractRef");
        EntitlementView v = view(p, id);
        if (validTo.equals(v.validTo()) && (contractRef == null || contractRef.equals(v.contractRef()))) return v;
        if (!v.status().equals("ACTIVE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        if (!validTo.isAfter(v.validTo())) throw new IllegalArgumentException("Invalid validTo");
        insertEvent(p.scope().tenantId(), id, "RENEWED", null, contractRef, validTo, null, null, null, p.actor());
        audit.record(p, "ENTITLEMENT_RENEW", "sub_entitlement", id.toString(), PURPOSE_NAME, "RENEWED");
        return view(p, id);
    }

    /** A tenant administrator other than the selector approves a change of seats or features. Step-up required. */
    @Transactional
    public EntitlementView change(Principal p, UUID id, int seats, List<String> features, String decisionRef) {
        gate.require(p, "ENTITLEMENT_CHANGE", APPROVE);
        checkSeats(seats); Check.match(decisionRef, Check.REF, "decisionRef");
        String f = checkFeatures(p, "ENTITLEMENT_CHANGE", id.toString(), features);
        EntitlementView v = view(p, id);
        if (seats == v.seats() && f.equals(join(v.features()))) return v;
        if (!v.status().equals("ACTIVE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        if (p.actor().equals(v.selectedBy())) throw reject(p, "ENTITLEMENT_CHANGE", id.toString(), "APPROVER_IS_SELECTOR");
        insertEvent(p.scope().tenantId(), id, "CHANGED", decisionRef, null, null, seats, f, null, p.actor());
        audit.record(p, "ENTITLEMENT_CHANGE", "sub_entitlement", id.toString(), PURPOSE_NAME, "CHANGED");
        return view(p, id);
    }

    /** Records that SaaS fees are unpaid. Commercial features stop; urgent and statutory channels never do. No payment is taken or moved here. */
    @Transactional
    public EntitlementView recordPaymentLapse(Principal p, UUID id, String reasonCode) {
        gate.require(p, "ENTITLEMENT_PAYMENT_LAPSE", ADMIN);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        EntitlementView v = view(p, id);
        if (v.paymentLapsed()) return v;
        if (!v.status().equals("ACTIVE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        insertEvent(p.scope().tenantId(), id, "PAYMENT_LAPSED", null, null, null, null, null, reasonCode, p.actor());
        audit.record(p, "ENTITLEMENT_PAYMENT_LAPSE", "sub_entitlement", id.toString(), PURPOSE_NAME, "PAYMENT_LAPSED");
        return view(p, id);
    }

    @Transactional
    public EntitlementView restorePayment(Principal p, UUID id) {
        gate.require(p, "ENTITLEMENT_PAYMENT_RESTORE", ADMIN);
        EntitlementView v = view(p, id);
        if (!v.paymentLapsed()) return v;
        if (!v.status().equals("ACTIVE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        insertEvent(p.scope().tenantId(), id, "PAYMENT_RESTORED", null, null, null, null, null, null, p.actor());
        audit.record(p, "ENTITLEMENT_PAYMENT_RESTORE", "sub_entitlement", id.toString(), PURPOSE_NAME, "PAYMENT_RESTORED");
        return view(p, id);
    }

    /** Ends an entitlement. Final. Statutory reporting continues under the STATUTORY_ONLY fallback. */
    @Transactional
    public EntitlementView expire(Principal p, UUID id, String reasonCode) {
        gate.require(p, "ENTITLEMENT_EXPIRE", ADMIN);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        EntitlementView v = view(p, id);
        if (v.status().equals("EXPIRED")) return v;
        insertEvent(p.scope().tenantId(), id, "EXPIRED", null, null, null, null, null, reasonCode, p.actor());
        audit.record(p, "ENTITLEMENT_EXPIRE", "sub_entitlement", id.toString(), PURPOSE_NAME, "EXPIRED");
        return view(p, id);
    }

    /** Whether an organisation may use a feature now. Protected channels are always available; otherwise the fallback is STATUTORY_ONLY. */
    @Transactional(readOnly = true)
    public Access access(Principal p, String orgRef, String feature) {
        gate.require(p, "ENTITLEMENT_READ", READ);
        Check.match(orgRef, Check.REF, "orgRef"); Check.match(feature, Check.CODE, "feature");
        if (!EntitlementRules.PROTECTED.contains(feature) && !EntitlementRules.FEATURES.contains(feature) && !EntitlementRules.CLINICAL.contains(feature)) throw new IllegalArgumentException("Invalid feature");
        LocalDate today = LocalDate.now();
        var all = db.queryForList("select entitlement_id from sub_entitlement where tenant_id=? and org_ref=? order by created_at desc", UUID.class, p.scope().tenantId(), orgRef).stream().map(i -> view(p, i)).toList();
        EntitlementView best = all.stream().filter(v -> v.status().equals("ACTIVE") && !today.isBefore(v.validFrom()) && !today.isAfter(v.validTo())).findFirst()
            .orElse(all.stream().filter(v -> v.status().equals("ACTIVE")).findFirst().orElse(all.isEmpty() ? null : all.getFirst()));
        String r = best == null ? EntitlementRules.access(feature, null, false, null, null, Set.of(), today)
            : EntitlementRules.access(feature, best.status(), best.paymentLapsed(), best.validFrom(), best.validTo(), Set.copyOf(best.features()), today);
        boolean ok = EntitlementRules.allowed(r);
        return new Access(orgRef, feature, ok, r, ok && !r.equals("PROTECTED_CHANNEL") ? null : EntitlementRules.FALLBACK, best == null ? null : best.entitlementId());
    }

    /**
     * Enforcement entry point for feature modules: returns the access decision when allowed and refuses (with a denial audit) otherwise.
     * Protected statutory/urgent channels always pass, so unpaid fees never block them.
     */
    @Transactional
    public Access requireFeature(Principal p, String orgRef, String feature) {
        Access a = access(p, orgRef, feature);
        if (!a.allowed()) throw reject(p, "ENTITLEMENT_FEATURE_USE", orgRef + "/" + feature, a.reasonCode());
        return a;
    }

    /** CSV export of the entitlement register (no personal data: organisation, plan and contract references only). */
    @Transactional
    public String exportCsv(Principal p, String status, String search) {
        gate.require(p, "ENTITLEMENT_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATUSES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 100) throw new IllegalArgumentException("Invalid search");
        // Full register, no row cap: filters apply over every entitlement of the tenant.
        var rows = db.queryForList("select entitlement_id from sub_entitlement where tenant_id=? order by created_at desc", UUID.class, p.scope().tenantId()).stream().map(i -> view(p, i))
            .filter(v -> status == null || status.isBlank() || v.status().equals(status))
            .filter(v -> q.isEmpty() || v.orgRef().toLowerCase(Locale.ROOT).contains(q) || v.planRef().toLowerCase(Locale.ROOT).contains(q)
                || (v.sponsorRef() != null && v.sponsorRef().toLowerCase(Locale.ROOT).contains(q)) || (v.contractRef() != null && v.contractRef().toLowerCase(Locale.ROOT).contains(q)))
            .toList();
        audit.record(p, "ENTITLEMENT_EXPORT", "sub_entitlement", "register", PURPOSE_NAME, "EXPORTED:" + rows.size());
        StringBuilder b = new StringBuilder("entitlement_id,org_ref,plan_ref,plan_kind,sponsor_ref,contract_ref,seats,features,valid_from,valid_to,status,payment_lapsed\n");
        for (var v : rows) b.append(String.join(",", v.entitlementId().toString(), csv(v.orgRef()), csv(v.planRef()), v.planKind(), csv(v.sponsorRef()), csv(v.contractRef()),
            Integer.toString(v.seats()), csv(String.join(";", v.features())), v.validFrom().toString(), v.validTo().toString(), v.status(), Boolean.toString(v.paymentLapsed()))).append('\n');
        return b.toString();
    }

    static String csv(String v) {
        if (v == null) return "";
        String s = v.matches("^[=+\\-@].*") ? "'" + v : v;
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    @Transactional(readOnly = true)
    public EntitlementView detail(Principal p, UUID id) { gate.require(p, "ENTITLEMENT_READ", READ); return view(p, id); }

    @Transactional(readOnly = true)
    public List<EntitlementView> list(Principal p, String status, String search) { return Keyset.all((c, n) -> listPage(p, status, search, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<EntitlementView> listPage(Principal p, String status, String search, String cursor, Integer limit) {
        gate.require(p, "ENTITLEMENT_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATUSES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 100) throw new IllegalArgumentException("Invalid search");
        String st = status == null || status.isBlank() ? null : status;
        return Keyset.ofIds(db, "sub_entitlement", "entitlement_id", "created_at", " and (?::text is null or case when exists(select 1 from sub_event e where e.tenant_id=sub_entitlement.tenant_id and e.entitlement_id=sub_entitlement.entitlement_id and e.kind='EXPIRED') then 'EXPIRED' when exists(select 1 from sub_event e where e.tenant_id=sub_entitlement.tenant_id and e.entitlement_id=sub_entitlement.entitlement_id and e.kind='ACTIVATED') then 'ACTIVE' when exists(select 1 from sub_event e where e.tenant_id=sub_entitlement.tenant_id and e.entitlement_id=sub_entitlement.entitlement_id and e.kind='APPROVED') then 'APPROVED' else 'SELECTED' end=?) and (?='' or strpos(lower(org_ref),?)>0 or strpos(lower(plan_ref),?)>0 or strpos(lower(coalesce(sponsor_ref,'')),?)>0 or strpos(lower(coalesce((select e.contract_ref from sub_event e where e.tenant_id=sub_entitlement.tenant_id and e.entitlement_id=sub_entitlement.entitlement_id and e.kind='RENEWED' and e.contract_ref is not null order by e.seq desc limit 1),contract_ref,'')),?)>0)", p.scope().tenantId(), new Object[] { st, st, q, q, q, q, q }, cursor, limit, i -> view(p, i));
    }

    /** Active tenants and sponsored seats. Counts entitlements whose validity overlaps the period (default: today). Missing is never zero: no events means no watermark. */
    @Transactional(readOnly = true)
    public Report report(Principal p, LocalDate periodStart, LocalDate periodEnd) {
        gate.require(p, "ENTITLEMENT_REPORT", READ);
        LocalDate today = LocalDate.now();
        LocalDate ps = periodStart == null ? today : periodStart, pe = periodEnd == null ? ps : periodEnd;
        if (pe.isBefore(ps) || ps.plusDays(3660).isBefore(pe)) throw new IllegalArgumentException("Invalid period");
        UUID t = p.scope().tenantId();
        long[] n = new long[9]; Set<String> tenants = new HashSet<>();
        // One row per plan, read in a single pass: its latest dates and seats, and how far it has come.
        db.query("select e.org_ref,e.plan_kind,coalesce(c.seats,e.seats),e.valid_from,coalesce(r.valid_to,e.valid_to),coalesce(x.expired,false),coalesce(x.active,false),coalesce(x.approved,false),coalesce(l.kind='PAYMENT_LAPSED',false) from sub_entitlement e"
            + " left join (select distinct on (entitlement_id) entitlement_id,seats from sub_event where tenant_id=? and kind='CHANGED' order by entitlement_id,seq desc) c on c.entitlement_id=e.entitlement_id"
            + " left join (select distinct on (entitlement_id) entitlement_id,valid_to from sub_event where tenant_id=? and kind='RENEWED' order by entitlement_id,seq desc) r on r.entitlement_id=e.entitlement_id"
            + " left join (select distinct on (entitlement_id) entitlement_id,kind from sub_event where tenant_id=? and kind in ('PAYMENT_LAPSED','PAYMENT_RESTORED') order by entitlement_id,seq desc) l on l.entitlement_id=e.entitlement_id"
            + " left join (select entitlement_id,bool_or(kind='EXPIRED') as expired,bool_or(kind='ACTIVATED') as active,bool_or(kind='APPROVED') as approved from sub_event where tenant_id=? group by entitlement_id) x on x.entitlement_id=e.entitlement_id"
            + " where e.tenant_id=?", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                LocalDate vf = date(rs.getDate(4)), vt = date(rs.getDate(5));
                if (vt.isBefore(ps) || pe.isBefore(vf)) return;
                n[0]++;
                if (rs.getBoolean(6)) { n[4]++; return; }
                if (!rs.getBoolean(7)) { n[rs.getBoolean(8) ? 2 : 1]++; return; }
                n[3]++; tenants.add(rs.getString(1));
                if (rs.getString(2).equals("SPONSORED")) n[5] += rs.getInt(3); else n[6] += rs.getInt(3);
                if (rs.getBoolean(9)) n[7]++;
                if (EntitlementRules.expiringWithin(vt, today, EntitlementRules.EXPIRING_DAYS)) n[8]++;
            }, t, t, t, t, t);
        var wm = db.query("select greatest((select max(occurred_at) from sub_event where tenant_id=?),(select max(created_at) from sub_entitlement where tenant_id=?))", (rs, i) -> rs.getTimestamp(1), t, t);
        Instant watermark = wm.isEmpty() || wm.getFirst() == null ? null : wm.getFirst().toInstant();
        return new Report(n[0], n[1], n[2], n[3], n[4], tenants.size(), n[5], n[6], n[7], n[8], EntitlementRules.EXPIRING_DAYS, ps, pe, "active-tenants-sponsored-seats/v1", watermark);
    }
}
