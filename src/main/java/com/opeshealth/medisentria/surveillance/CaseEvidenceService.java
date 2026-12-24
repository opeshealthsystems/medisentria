package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.patients.PatientIdentityService;
import com.opeshealth.medisentria.surveillance.LaboratoryService.ResultView;
import com.opeshealth.medisentria.surveillance.SurveillanceService.SignalView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-05: checks a case's evidence reference (a specimen reference or a result id) against the laboratory results held here, and puts the revisions side by side.
 * It only informs and records what a person decided: a classification is never changed here. A facility-scoped reader is only told about results received at their facilities;
 * for anything else the answer is the same as for a reference that does not exist. Result values are shown only to people who may read laboratory results.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CaseEvidenceService {
    private static final String PURPOSE = "disease_surveillance";
    /** interpretation, value, method and resultId are null when the reader may not read laboratory results. changed names the fields that differ from the version before. */
    public record ResultRevision(UUID resultId, String testCode, int version, String state, String interpretation, String value, String methodCode, Instant receivedAt, Instant verifiedAt, boolean cited, List<String> changed) {}
    public record CaseRevision(UUID signalId, String sourceVersion, String conditionCode, String patientLink, Instant eventTime, LocalDate onsetDate, String state, String classification, Instant reportedAt, List<String> changed) {}
    public record Review(String decision, String reasonCode, String actor, Instant at, boolean current) {}
    /**
     * status: VERIFIED, AMENDED or WITHDRAWN (since it was cited), NOT_VERIFIED (held only), REJECTED, VERSION_NOT_HELD, NOT_FOUND.
     * basis identifies the evidence as it stands now; a review names it, so nobody signs off evidence that changed while they were reading.
     */
    public record EvidenceView(String status, boolean conflictsWithClassification, boolean conflictingResults, List<UUID> conflictingCases, boolean reviewNeeded, String basis,
                               List<ResultRevision> results, List<CaseRevision> caseRevisions, List<Review> reviews) {}
    public record ReviewCommand(UUID reviewId, String basis, String decision, String reasonCode) {}
    public record ReviewItem(UUID signalId, String conditionCode, Instant eventTime, String classification, String status, boolean conflictsWithClassification, boolean conflictingResults, boolean reviewNeeded) {}

    private record Assessment(String status, boolean contradicts, boolean mixed, List<UUID> others, String basis, List<ResultView> chain, Set<UUID> cited) {
        boolean flagged() { return contradicts || mixed || status.equals("AMENDED") || status.equals("WITHDRAWN"); }
    }
    /** What the reader may know about results: facilities null for everything, and whether they may see values. */
    private record Reader(UUID[] facilities, boolean values) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final SurveillanceService surveillance;
    private final PatientIdentityService patients;
    public CaseEvidenceService(JdbcTemplate db, Gate gate, AuditService audit, SurveillanceService surveillance, PatientIdentityService patients) { this.db = db; this.gate = gate; this.audit = audit; this.surveillance = surveillance; this.patients = patients; }

    private Reader reader(Principal p, Set<UUID> facilities) {
        boolean lab = gate.can(p, LaboratoryService.READ);
        return new Reader(lab || facilities == null ? null : facilities.toArray(UUID[]::new), lab);
    }

    @Transactional(readOnly = true)
    public EvidenceView evidence(Principal p, UUID signalId) {
        Reader reader = reader(p, gate.requireScoped(p, "CASE_EVIDENCE_READ", SurveillanceService.READ));
        return view(p, surveillance.signalDetail(p, signalId), reader);
    }

    /** A person other than the one who reported the evidence records what they decided. Changing the case itself stays a separate action (correct, split or retract). */
    @Transactional
    public EvidenceView review(Principal p, UUID signalId, ReviewCommand c) {
        Reader reader = reader(p, gate.requireScoped(p, "CASE_EVIDENCE_REVIEW", SurveillanceService.REVIEW));
        Check.required(c, "command"); Check.required(c.reviewId(), "reviewId"); Check.match(c.basis(), Check.CODE, "basis");
        Check.in(c.decision(), Set.of("CASE_STANDS", "CASE_TO_CHANGE"), "decision"); Check.match(c.reasonCode(), Check.CODE, "reasonCode");
        SignalView s = surveillance.signalDetail(p, signalId);
        UUID t = p.scope().tenantId();
        var prior = db.queryForList("select signal_id,basis,decision,reason_code from case_evidence_review where tenant_id=? and review_id=?", t, c.reviewId());
        if (!prior.isEmpty()) {
            var o = prior.getFirst();
            if (signalId.equals(o.get("signal_id")) && c.basis().equals(o.get("basis")) && c.decision().equals(o.get("decision")) && c.reasonCode().equals(o.get("reason_code"))) return view(p, s, reader);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (s.state().equals("RETRACTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_RETRACTED");
        Assessment a = assess(p, s, reader);
        if (!a.basis().equals(c.basis())) throw new FoundationExceptions.Conflict("EVIDENCE_CHANGED");
        if (!a.flagged()) throw gate.reject(p, "CASE_EVIDENCE_REVIEW", "case_signal", signalId.toString(), PURPOSE, "NO_EVIDENCE_CHANGE_TO_REVIEW");
        if (s.ingestedBy().equals(p.actor())) throw gate.reject(p, "CASE_EVIDENCE_REVIEW", "case_signal", signalId.toString(), PURPOSE, "SELF_REVIEW");
        db.update("insert into case_evidence_review(tenant_id,review_id,signal_id,basis,decision,reason_code,actor) values (?,?,?,?,?,?,?)", t, c.reviewId(), signalId, c.basis(), c.decision(), c.reasonCode(), p.actor());
        audit.record(p, "CASE_EVIDENCE_REVIEW", "case_signal", signalId.toString(), PURPOSE, c.decision());
        return view(p, s, reader);
    }

    private static final String VERIFIED = "exists(select 1 from lab_result_event v where v.tenant_id=%1$s.tenant_id and v.result_id=%1$s.result_id and v.state='VERIFIED')";
    /** Cheap SQL test for "may need a review"; each hit is then assessed exactly. Of two conflicting cases, the one citing the result that is not positive is always found by it. */
    /** The results whose standing may have changed, looked up once per question rather than once per case: with many cases and few changes the list would otherwise read every result for every case. */
    private static final String CHANGED_RESULT = " from lab_result r where r.tenant_id=? and (exists(select 1 from lab_result_withdrawal w where w.tenant_id=r.tenant_id and w.result_id=r.result_id)"
        + " or (r.interpretation<>'POSITIVE' and " + VERIFIED.formatted("r") + ")"
        + " or exists(select 1 from lab_result n where n.tenant_id=r.tenant_id and n.specimen_ref=r.specimen_ref and n.test_code=r.test_code and n.source_version>r.source_version and " + VERIFIED.formatted("n") + "))";
    private static final String MAY_NEED_REVIEW = " and (?::uuid[] is null or facility_id = any(?::uuid[])) and not exists(select 1 from case_signal_event e where e.tenant_id=case_signal.tenant_id and e.signal_id=case_signal.signal_id and e.state='RETRACTED')"
        + " and (evidence_ref in (select r.specimen_ref" + CHANGED_RESULT + ") or lower(evidence_ref) in (select r.result_id::text" + CHANGED_RESULT + "))";

    /** Cases whose laboratory evidence was amended, withdrawn, contradicts the classification or conflicts with another result, and that nobody has reviewed since. */
    @Transactional(readOnly = true)
    public Keyset.Page<ReviewItem> reviewsPage(Principal p, String cursor, Integer limit) {
        Set<UUID> facilities = gate.requireScoped(p, "CASE_EVIDENCE_LIST", SurveillanceService.READ);
        Reader reader = reader(p, facilities);
        UUID[] fac = facilities == null ? null : facilities.toArray(UUID[]::new);
        UUID t = p.scope().tenantId();
        return Keyset.filled(cursor, limit, (c, n) -> Keyset.ofIds(db, "case_signal", "signal_id", "ingested_at", MAY_NEED_REVIEW, p.scope().tenantId(), new Object[] { fac, fac, t, t }, c, n, id -> {
            SignalView s = surveillance.signal(p, id);
            Assessment a = assess(p, s, reader);
            return new ReviewItem(id, s.conditionCode(), s.eventTime(), classification(p, s), a.status(), a.contradicts(), a.mixed(), needed(p, s, a));
        }), ReviewItem::reviewNeeded);
    }

    /** Whether results of this person contradict each other and nobody has decided about it yet, as far as the caller may know. */
    boolean conflictUnreviewed(Principal p, SignalView s, UUID[] facilities) {
        Assessment a = assess(p, s, reader(p, facilities == null ? null : Set.of(facilities)));
        return a.mixed() && needed(p, s, a);
    }

    // ---------- assessment ----------
    /** All versions, oldest first, of the results a reference names, as far as the reader may know of them. */
    private List<ResultView> chain(UUID tenant, String reference, Reader reader) {
        UUID id = null;
        try { id = UUID.fromString(reference); } catch (IllegalArgumentException specimen) { /* a specimen reference */ }
        return db.query(LaboratoryService.SELECT + "where r.tenant_id=? and (r.specimen_ref=? or exists(select 1 from lab_result q where q.tenant_id=r.tenant_id and q.result_id=?::uuid and q.specimen_ref=r.specimen_ref and q.test_code=r.test_code))"
            + " and (?::uuid[] is null or r.facility_id = any(?::uuid[])) order by r.test_code,r.source_version", LaboratoryService.MAP, tenant, reference, id, reader.facilities(), reader.facilities());
    }

    /** The version the case rests on: the result it names, else the version number it gives, else the one that was verified when it was reported. Empty when it gives a version that is not held. */
    private static Optional<ResultView> cited(SignalView s, List<ResultView> versions) {
        for (ResultView r : versions) if (r.resultId().toString().equalsIgnoreCase(s.evidenceRef())) return Optional.of(r);
        if (s.sourceVersion().matches("[vV]?[0-9]{1,3}")) {
            int n = Integer.parseInt(s.sourceVersion().replaceAll("[vV]", ""));
            return versions.stream().filter(r -> r.sourceVersion() == n).findFirst();
        }
        List<ResultView> verified = versions.stream().filter(r -> r.verifiedAt() != null && !r.state().equals("REJECTED")).toList();
        List<ResultView> then = verified.stream().filter(r -> !r.verifiedAt().isAfter(s.ingestedAt())).toList();
        return Optional.of((!then.isEmpty() ? then : !verified.isEmpty() ? verified : versions).getLast());
    }

    private static final List<String> MOST_URGENT = List.of("WITHDRAWN", "AMENDED", "VERIFIED", "NOT_VERIFIED", "REJECTED", "VERSION_NOT_HELD", "NOT_FOUND");

    private Assessment assess(Principal p, SignalView s, Reader reader) {
        UUID t = p.scope().tenantId();
        Set<String> linked = new HashSet<>(db.queryForList("select distinct k.system_uri||'|'||k.test_code from lab_condition_link k where k.tenant_id=? and k.code_system=? and k.code_version=? and k.condition_code=? and " + CaseSuggestionService.IN_FORCE,
            String.class, t, s.codeSystem(), s.codeVersion(), s.conditionCode()));
        List<ResultView> chain = relevant(chain(t, s.evidenceRef(), reader), linked);
        Set<UUID> cited = new HashSet<>();
        String status = "NOT_FOUND";
        for (List<ResultView> versions : chain.stream().collect(Collectors.groupingBy(ResultView::testCode, TreeMap::new, Collectors.toList())).values()) {
            var r = cited(s, versions);
            r.ifPresent(x -> cited.add(x.resultId()));
            String one = r.map(x -> switch (x.state()) {
                case "UNVERIFIED" -> "NOT_VERIFIED";
                case "SUPERSEDED" -> versions.stream().filter(v -> !Set.of("UNVERIFIED", "REJECTED").contains(v.state())).toList().getLast().state().equals("WITHDRAWN") ? "WITHDRAWN" : "AMENDED";
                default -> x.state();
            }).orElse("VERSION_NOT_HELD");
            if (MOST_URGENT.indexOf(one) < MOST_URGENT.indexOf(status)) status = one;
        }
        String cls = classification(p, s);
        Set<String> now = chain.stream().filter(ResultView::effective).map(ResultView::interpretation).collect(Collectors.toSet());
        boolean contradicts = !now.isEmpty() && !now.contains("POSITIVE") && (now.contains("NEGATIVE") ? "PROBABLE".equals(cls) || "CONFIRMED".equals(cls) : "CONFIRMED".equals(cls));

        // Results in force of the same person and condition within the rule's episode window: every case the reader may see, and results linked to the episode.
        Map<UUID, ResultView> all = new LinkedHashMap<>();
        Map<UUID, Set<UUID>> byCase = new LinkedHashMap<>();
        chain.stream().filter(ResultView::effective).forEach(r -> all.put(r.resultId(), r));
        for (SignalView o : sameIllness(p, s)) {
            var held = relevant(chain(t, o.evidenceRef(), reader), linked).stream().filter(ResultView::effective).toList();
            held.forEach(r -> all.put(r.resultId(), r));
            byCase.put(o.signalId(), held.stream().map(ResultView::resultId).collect(Collectors.toSet()));
        }
        if (s.episodeId() != null) relevant(db.query(LaboratoryService.SELECT + "where r.tenant_id=? and exists(select 1 from lab_episode_link l where l.tenant_id=r.tenant_id and l.result_id=r.result_id and l.episode_id=?) and (?::uuid[] is null or r.facility_id = any(?::uuid[]))",
            LaboratoryService.MAP, t, s.episodeId(), reader.facilities(), reader.facilities()), linked).stream().filter(ResultView::effective).forEach(r -> all.put(r.resultId(), r));
        Set<UUID> mixed = new TreeSet<>();
        for (List<ResultView> group : all.values().stream().collect(Collectors.groupingBy(r -> linked.contains(key(r)) ? "" : key(r))).values()) {
            Set<String> found = group.stream().map(ResultView::interpretation).collect(Collectors.toSet());
            if (found.contains("POSITIVE") && found.contains("NEGATIVE")) group.stream().filter(r -> !r.interpretation().equals("INDETERMINATE")).forEach(r -> mixed.add(r.resultId()));
        }
        List<UUID> others = byCase.entrySet().stream().filter(e -> e.getValue().stream().anyMatch(mixed::contains)).map(Map.Entry::getKey).toList();
        String basis = digest(status + "|" + contradicts + "|" + mixed + "|" + chain.stream().filter(r -> !r.state().equals("UNVERIFIED")).map(r -> r.resultId() + ":" + r.state()).sorted().toList());
        return new Assessment(status, contradicts, !mixed.isEmpty(), others, basis, chain, cited);
    }
    private static String key(ResultView r) { return r.systemUri() + "|" + r.testCode(); }
    /** When an approved link says which tests speak about this condition, other tests on the same specimen are left out. */
    private static List<ResultView> relevant(List<ResultView> rows, Set<String> linked) {
        return rows.stream().anyMatch(r -> linked.contains(key(r))) ? rows.stream().filter(r -> linked.contains(key(r))).toList() : rows;
    }

    private List<SignalView> sameIllness(Principal p, SignalView s) {
        if (s.policyId() == null) return List.of();
        var ids = db.queryForList("select signal_id from case_signal where tenant_id=? and patient_link = any(?::text[]) and code_system=? and code_version=? and condition_code=? and signal_id<>?"
            + " and abs(extract(epoch from (event_time - ?::timestamptz))) <= ? * 86400 order by event_time desc, signal_id limit 50", UUID.class, p.scope().tenantId(), patients.resolve(p, s.patientLink()).aliases().toArray(String[]::new),
            s.codeSystem(), s.codeVersion(), s.conditionCode(), s.signalId(), java.sql.Timestamp.from(s.eventTime()), surveillance.policy(p, s.policyId()).episodeWindowDays());
        return ids.stream().map(id -> surveillance.visibleSignal(p, id)).flatMap(Optional::stream).filter(x -> !x.state().equals("RETRACTED")).toList();
    }

    /** The classification that counts: a correction of the case's episode replaces the one first given. */
    private String classification(Principal p, SignalView s) {
        if (s.episodeId() == null) return s.classification();
        return db.queryForList("select classification from episode_correction where tenant_id=? and episode_id=? order by seq desc limit 1", String.class, p.scope().tenantId(), s.episodeId()).stream().findFirst().orElse(s.classification());
    }

    private boolean needed(Principal p, SignalView s, Assessment a) {
        return a.flagged() && !s.state().equals("RETRACTED") && db.queryForList("select 1 from case_evidence_review where tenant_id=? and signal_id=? and basis=? limit 1", Integer.class, p.scope().tenantId(), s.signalId(), a.basis()).isEmpty();
    }

    private EvidenceView view(Principal p, SignalView s, Reader reader) {
        UUID t = p.scope().tenantId();
        Assessment a = assess(p, s, reader);
        List<ResultRevision> results = new ArrayList<>();
        ResultView last = null;
        for (ResultView r : a.chain()) {
            ResultView before = last != null && last.testCode().equals(r.testCode()) ? last : null;
            List<String> changed = new ArrayList<>();
            if (before != null) {
                if (!before.interpretation().equals(r.interpretation())) changed.add("interpretation");
                if (!before.resultValue().equals(r.resultValue())) changed.add("value");
                if (!before.methodCode().equals(r.methodCode())) changed.add("methodCode");
            }
            boolean v = reader.values();
            results.add(new ResultRevision(v ? r.resultId() : null, r.testCode(), r.sourceVersion(), r.state(), v ? r.interpretation() : null, v ? r.resultValue() : null, v ? r.methodCode() : null, r.receivedAt(), r.verifiedAt(), a.cited().contains(r.resultId()), changed));
            last = r;
        }
        // Reports of the same evidence: the same reference, or another version of the same result.
        Set<String> references = new HashSet<>(Set.of(s.evidenceRef()));
        a.chain().forEach(r -> { references.add(r.resultId().toString()); references.add(r.specimenRef()); });
        List<CaseRevision> cases = new ArrayList<>();
        SignalView prev = null;
        for (UUID id : db.queryForList("select signal_id from case_signal where tenant_id=? and evidence_ref = any(?::text[]) order by ingested_at,signal_id limit 20", UUID.class, t, references.toArray(String[]::new))) {
            SignalView x = surveillance.visibleSignal(p, id).orElse(null);
            if (x == null) continue;
            List<String> changed = new ArrayList<>();
            if (prev != null) {
                if (!prev.conditionCode().equals(x.conditionCode()) || !prev.codeSystem().equals(x.codeSystem()) || !prev.codeVersion().equals(x.codeVersion())) changed.add("conditionCode");
                if (!prev.patientLink().equals(x.patientLink())) changed.add("patientLink");
                if (!prev.eventTime().equals(x.eventTime())) changed.add("eventTime");
                if (!Objects.equals(prev.onsetDate(), x.onsetDate())) changed.add("onsetDate");
                if (!Objects.equals(prev.classification(), x.classification())) changed.add("classification");
            }
            cases.add(new CaseRevision(x.signalId(), x.sourceVersion(), x.conditionCode(), x.patientLink(), x.eventTime(), x.onsetDate(), x.state(), x.classification(), x.ingestedAt(), changed));
            prev = x;
        }
        var reviews = db.query("select decision,reason_code,actor,created_at,basis from case_evidence_review where tenant_id=? and signal_id=? order by created_at desc limit 50",
            (rs, i) -> new Review(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(), a.basis().equals(rs.getString(5))), t, s.signalId());
        return new EvidenceView(a.status(), a.contradicts(), a.mixed(), a.others(), needed(p, s, a), a.basis(), results, cases, reviews);
    }

    private static String digest(String text) {
        try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8))).substring(0, 40); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
