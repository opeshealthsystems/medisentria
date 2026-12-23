package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher;
import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.Person;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.programmes.ChildHealthRules.Cell;
import com.opeshealth.medisentria.programmes.ChildHealthRules.Rule;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.reporting.PopulationService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-20 Child health and nutrition. Follows the shared programme pattern (MS-15) rather than cloning it:
 * (1) children are registered through the already-integrated HealthCore FellegiSunterMatcher exactly as MS-11 registers people (auto match,
 * ambiguous and possible-duplicate refusals, a reviewer decision for a probable match); a child may be linked to its MS-11 immunisation person so the
 * record shows the governed immunisation follow-up; (2) the age-specific criteria are governed configuration, proposed and then approved by a
 * different person with step-up, and only while an MS-35 programme pack is ACTIVE for programme "child-health"; (3) a measurement carries unit,
 * method and source evidence, counts only once a different person verifies it, and a classification is only ever produced by evaluating a verified
 * measurement against the approved criteria (no hand-entered nutritional classification exists); (4) referral follow-up goes to a named authorised
 * person whose outcome is recorded once; (5) the report uses the approved MS-02 under-five denominator when one exists (missing is never zero) and
 * suppresses small cells. Everything is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ChildHealthService {
    static final String PURPOSE_NAME = "child_health_programme";
    static final String PROGRAMME_REF = "child-health";
    static final String UNDER_FIVE_BAND = "0-4";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final double CANDIDATE_FLOOR = 0.68;
    static final Set<String> GENDERS = Set.of("female", "male", "other", "unknown");
    static final Set<String> VERIFY_DECISIONS = Set.of("VERIFIED", "REJECTED");
    static final Set<String> CRITERIA_DECISIONS = Set.of("APPROVE", "REJECT");
    static final Set<String> OUTCOMES = Set.of("COMPLETED", "NOT_COMPLETED", "DECLINED");
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("child_health_officer", "chw"), PURPOSE, false);
    public static final Gate.Requirement REVIEW_IDENTITY = Gate.Requirement.of(Set.of("child_health_officer"), PURPOSE, false);
    public static final Gate.Requirement MEASURE = Gate.Requirement.of(Set.of("chw", "child_health_officer"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement CRITERIA_PROPOSE = Gate.Requirement.of(Set.of("child_health_officer"), PURPOSE, false);
    public static final Gate.Requirement CRITERIA_DECIDE = Gate.Requirement.of(Set.of("assigned_clinician"), PURPOSE, true);
    public static final Gate.Requirement EVALUATE = Gate.Requirement.of(Set.of("child_health_officer", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement REFER = Gate.Requirement.of(Set.of("child_health_officer"), PURPOSE, false);
    public static final Gate.Requirement OUTCOME = Gate.Requirement.of(Set.of("chw", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("child_health_officer", "chw", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("child_health_officer", "chw", "assigned_clinician"), PURPOSE, false);

    public record RuleInput(String measurementCode, String unit, String method, int minAgeMonths, int maxAgeMonths, BigDecimal lowerBound, BigDecimal upperBound, String classification) {}
    public record CriteriaView(UUID criteriaId, String versionLabel, String state, String proposedBy, String decidedBy, String approvalRef, String packVersion, List<Rule> rules) {}
    public record ChildCommand(UUID requestId, String familyName, String givenName, LocalDate birthDate, String gender, String areaCode, UUID immunisationPersonId) {}
    public record IdentityDecision(String type, UUID targetChildId, String reasonCode) {}
    public record Candidate(UUID childId, double score, String classification, String familyName, String givenName, LocalDate birthDate) {}
    public record Registration(UUID childId, String outcome, double score) {}
    public record MeasurementCommand(UUID measurementId, String measurementCode, BigDecimal measurement, String unit, String measurementMethod, String sourceEvidence, LocalDate measuredOn) {}
    public record MeasurementView(UUID measurementId, String measurementCode, BigDecimal measurement, String unit, String measurementMethod, String sourceEvidence, LocalDate measuredOn,
                                  int ageAtEventMonths, String actor, String verification, String verifiedBy, UUID evaluationId, String classification, String criteriaVersion) {}
    public record ReferralView(UUID referralId, UUID evaluationId, String referralRef, String assignee, LocalDate dueOn, String actor, String outcome, String outcomeBy, boolean overdue) {}
    public record ImmunisationStatus(boolean linked, int overdue, int due, int given) {}
    public record RecordView(UUID childId, String familyName, String givenName, LocalDate birthDate, String gender, String areaCode, String status,
                             List<MeasurementView> measurements, List<ReferralView> referrals, ImmunisationStatus immunisation, String createdBy, Instant createdAt) {}
    public record Page(List<RecordView> items, Instant asOf, long unverifiedMeasurements, long openReferrals) {}
    public record Report(String definitionVersion, String packVersion, LocalDate periodStart, LocalDate periodEnd, String areaCode, int suppressionThreshold, List<Cell> cells,
                         boolean denominatorAvailable, String denominatorSource, Integer denominatorYear, String screeningCoveragePercent, String referralCompletionPercent,
                         long unverifiedMeasurements, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final PackService packs;
    private final PopulationService population;
    private final ImmunisationService immunisation;
    public ChildHealthService(JdbcTemplate db, Gate gate, AuditService audit, PackService packs, PopulationService population, ImmunisationService immunisation) {
        this.db = db; this.gate = gate; this.audit = audit; this.packs = packs; this.population = population; this.immunisation = immunisation;
    }

    private RuntimeException reject(Principal p, String action, String type, Object id, String reason) {
        return gate.reject(p, action, type, String.valueOf(id), PURPOSE_NAME, reason);
    }
    private UUID t(Principal p) { return p.scope().tenantId(); }

    // ------------------------------------------------------------------ governed criteria
    @Transactional
    public CriteriaView proposeCriteria(Principal p, UUID criteriaId, String versionLabel, List<RuleInput> input) {
        gate.require(p, "CHILD_HEALTH_CRITERIA_PROPOSE", CRITERIA_PROPOSE);
        Check.required(criteriaId, "criteriaId"); Check.match(versionLabel, Check.CODE, "versionLabel"); Check.required(input, "rules");
        if (input.size() > 200) throw new IllegalArgumentException("Too many rules");
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) { RuleInput r = input.get(i); rules.add(new Rule(i + 1, r.measurementCode(), r.unit(), r.method(), r.minAgeMonths(), r.maxAgeMonths(), r.lowerBound(), r.upperBound(), r.classification())); }
        String bad = ChildHealthRules.problem(rules);
        if (bad != null) throw new IllegalArgumentException("Invalid " + bad);
        String hash = sha(String.valueOf(rules.stream().map(r -> new Rule(r.lineNo(), r.measurementCode(), r.unit(), r.method(), r.minAgeMonths(), r.maxAgeMonths(),
            r.lowerBound() == null ? null : r.lowerBound().stripTrailingZeros(), r.upperBound() == null ? null : r.upperBound().stripTrailingZeros(), r.classification())).toList()) + "|" + versionLabel);
        var prior = db.queryForList("select content_hash from ch_criteria_set where tenant_id=? and criteria_id=?", String.class, t(p), criteriaId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return criteria(p, criteriaId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from ch_criteria_set where tenant_id=? and version_label=?", Integer.class, t(p), versionLabel).isEmpty()) throw new FoundationExceptions.Conflict("VERSION_EXISTS");
        db.update("insert into ch_criteria_set(tenant_id,criteria_id,version_label,content_hash,proposed_by) values (?,?,?,?,?)", t(p), criteriaId, versionLabel, hash, p.actor());
        for (Rule r : rules)
            db.update("insert into ch_criteria_rule(tenant_id,criteria_id,line_no,measurement_code,unit,measurement_method,min_age_months,max_age_months,lower_bound,upper_bound,classification) values (?,?,?,?,?,?,?,?,?,?,?)",
                t(p), criteriaId, r.lineNo(), r.measurementCode(), r.unit(), r.method(), r.minAgeMonths(), r.maxAgeMonths(), r.lowerBound(), r.upperBound(), r.classification());
        audit.record(p, "CHILD_HEALTH_CRITERIA_PROPOSE", "ch_criteria_set", criteriaId.toString(), PURPOSE_NAME, "PROPOSED");
        return criteria(p, criteriaId);
    }

    /** A different person approves with step-up, and only while a programme pack is active: the criteria are bound to that pack version. */
    @Transactional
    public CriteriaView decideCriteria(Principal p, UUID criteriaId, String decision, String approvalRef) {
        gate.require(p, "CHILD_HEALTH_CRITERIA_DECIDE", CRITERIA_DECIDE);
        Check.required(criteriaId, "criteriaId"); Check.in(decision, CRITERIA_DECISIONS, "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        CriteriaView c = criteria(p, criteriaId);
        String state = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (!c.state().equals("PROPOSED")) {
            if (c.state().equals(state) && p.actor().equals(c.decidedBy()) && approvalRef.equals(c.approvalRef())) return c;
            throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
        }
        if (c.proposedBy().equals(p.actor())) throw reject(p, "CHILD_HEALTH_CRITERIA_DECIDE", "ch_criteria_set", criteriaId, "SELF_APPROVAL");
        UUID packId = null;
        if (state.equals("APPROVED")) {
            PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
            if (pack == null) throw reject(p, "CHILD_HEALTH_CRITERIA_DECIDE", "ch_criteria_set", criteriaId, "NO_ACTIVE_PACK");
            packId = pack.packId();
        }
        db.update("insert into ch_criteria_decision(tenant_id,criteria_id,decision,pack_id,approval_ref,actor) values (?,?,?,?,?,?)", t(p), criteriaId, state, packId, approvalRef, p.actor());
        audit.record(p, "CHILD_HEALTH_CRITERIA_DECIDE", "ch_criteria_set", criteriaId.toString(), PURPOSE_NAME, state);
        return criteria(p, criteriaId);
    }

    /** Every criteria set, read page by page; the web reads criteriaSetsPage. */
    @Transactional
    public List<CriteriaView> criteriaSets(Principal p) { return Keyset.all((c, n) -> criteriaSetsPage(p, c, n)); }

    @Transactional
    public Keyset.Page<CriteriaView> criteriaSetsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "CHILD_HEALTH_CRITERIA_LIST", READ);
        return Keyset.ofIds(db, "ch_criteria_set", "criteria_id", "created_at", "", t(p), new Object[0], cursor, limit, id -> criteria(p, id));
    }

    private CriteriaView criteria(Principal p, UUID id) {
        var head = db.query("select s.version_label,s.proposed_by,d.decision,d.actor,d.approval_ref,d.pack_id from ch_criteria_set s left join ch_criteria_decision d on d.tenant_id=s.tenant_id and d.criteria_id=s.criteria_id where s.tenant_id=? and s.criteria_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class) }, t(p), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        List<Rule> rules = db.query("select line_no,measurement_code,unit,measurement_method,min_age_months,max_age_months,lower_bound,upper_bound,classification from ch_criteria_rule where tenant_id=? and criteria_id=? order by line_no",
            (rs, i) -> new Rule(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9)), t(p), id);
        String packVersion = h[5] == null ? null : packs.packFor(p, (UUID) h[5]).versionLabel();
        return new CriteriaView(id, (String) h[0], h[2] == null ? "PROPOSED" : (String) h[2], (String) h[1], (String) h[3], (String) h[4], packVersion, rules);
    }

    /** The latest approved criteria whose pack is still the one active for the programme today. */
    private Optional<CriteriaView> inForce(Principal p) {
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        if (pack == null) return Optional.empty();
        var ids = db.queryForList("select criteria_id from ch_criteria_decision where tenant_id=? and decision='APPROVED' and pack_id=? order by seq desc limit 1", UUID.class, t(p), pack.packId());
        return ids.isEmpty() ? Optional.empty() : Optional.of(criteria(p, ids.getFirst()));
    }

    // ------------------------------------------------------------------ registration (HealthCore matcher, as MS-11)
    private List<Candidate> candidates(Principal p, ChildCommand c) {
        String key = FellegiSunterMatcher.phoneticKey(c.familyName());
        var rows = db.query("select child_id,family_name,given_name,birth_date,gender from ch_child where tenant_id=? and (family_key=? or birth_date=?) limit 500",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), new Person(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), null) }, t(p), key, c.birthDate());
        List<Candidate> out = new ArrayList<>();
        for (Object[] r : rows) {
            Person o = (Person) r[1];
            double s = FellegiSunterMatcher.score(c.familyName().trim(), c.givenName().trim(), c.birthDate(), c.gender().toLowerCase(Locale.ROOT), null, o);
            if (s >= CANDIDATE_FLOOR) out.add(new Candidate((UUID) r[0], s, FellegiSunterMatcher.classify(s), o.familyName(), o.givenName(), o.birthDate()));
        }
        out.sort(Comparator.comparingDouble(Candidate::score).reversed());
        return out;
    }
    private static void validate(ChildCommand c) {
        Check.required(c, "command"); Check.required(c.requestId(), "requestId"); Check.text(c.familyName(), 120, "familyName"); Check.text(c.givenName(), 120, "givenName");
        Check.required(c.birthDate(), "birthDate"); Check.in(c.gender() == null ? null : c.gender().toLowerCase(Locale.ROOT), GENDERS, "gender"); Check.match(c.areaCode(), Check.CODE, "areaCode");
        if (c.birthDate().isAfter(LocalDate.now()) || c.birthDate().isBefore(LocalDate.now().minusYears(18))) throw new IllegalArgumentException("Invalid birthDate");
    }
    private static String sha(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private static String fingerprint(ChildCommand c) {
        return sha(String.join("|", c.familyName().trim().toLowerCase(Locale.ROOT), c.givenName().trim().toLowerCase(Locale.ROOT), c.birthDate().toString(),
            c.gender().toLowerCase(Locale.ROOT), c.areaCode(), String.valueOf(c.immunisationPersonId())));
    }

    /** Possible matches; details travel in a request body, never in a URL. */
    @Transactional
    public List<Candidate> findCandidates(Principal p, ChildCommand c) {
        gate.require(p, "CHILD_HEALTH_CANDIDATES", REGISTER);
        validate(c);
        return candidates(p, c);
    }

    @Transactional
    public Registration register(Principal p, ChildCommand c, IdentityDecision decision) {
        gate.require(p, "CHILD_HEALTH_REGISTER", REGISTER);
        validate(c);
        String fp = fingerprint(c);
        var prior = db.query("select fingerprint,outcome,child_id,score from ch_registration where tenant_id=? and request_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getDouble(4) }, t(p), c.requestId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (!o[0].equals(fp)) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
            return new Registration((UUID) o[2], (String) o[1], (Double) o[3]);
        }
        if (c.immunisationPersonId() != null && immunisation.followUpFor(p, c.immunisationPersonId()).isEmpty())
            throw reject(p, "CHILD_HEALTH_REGISTER", "imm_person", c.immunisationPersonId(), "IMMUNISATION_PERSON_UNKNOWN");
        List<Candidate> found = candidates(p, c);
        String outcome; UUID child; double score = found.isEmpty() ? 0.0 : found.getFirst().score();
        if (decision != null) {
            gate.require(p, "CHILD_HEALTH_IDENTITY_REVIEW", REVIEW_IDENTITY);
            Check.in(decision.type(), Set.of("SAME", "DIFFERENT"), "decision"); Check.match(decision.reasonCode(), Check.CODE, "reasonCode");
            if (decision.type().equals("SAME")) {
                Check.required(decision.targetChildId(), "targetChildId");
                var hit = found.stream().filter(x -> x.childId().equals(decision.targetChildId())).findFirst();
                if (hit.isEmpty()) throw reject(p, "CHILD_HEALTH_REGISTER", "ch_child", decision.targetChildId(), "NOT_A_CANDIDATE");
                outcome = "MATCHED"; child = hit.get().childId(); score = hit.get().score();
            } else { outcome = "CREATED"; child = null; }
        } else {
            List<Candidate> strong = found.stream().filter(x -> x.classification().equals("AUTO_MATCH")).toList();
            if (strong.size() > 1) throw reject(p, "CHILD_HEALTH_REGISTER", "ch_child", c.requestId(), "AMBIGUOUS_PERSON");
            if (strong.size() == 1) { outcome = "MATCHED"; child = strong.getFirst().childId(); score = strong.getFirst().score(); }
            else if (!found.isEmpty()) throw reject(p, "CHILD_HEALTH_REGISTER", "ch_child", c.requestId(), "POSSIBLE_DUPLICATE_PERSON");
            else { outcome = "CREATED"; child = null; }
        }
        if (child == null) {
            child = UUID.randomUUID();
            db.update("insert into ch_child(tenant_id,child_id,family_name,given_name,birth_date,gender,family_key,area_code,immunisation_person_id,created_by) values (?,?,?,?,?,?,?,?,?,?)",
                t(p), child, c.familyName().trim(), c.givenName().trim(), c.birthDate(), c.gender().toLowerCase(Locale.ROOT), FellegiSunterMatcher.phoneticKey(c.familyName()), c.areaCode(), c.immunisationPersonId(), p.actor());
        }
        db.update("insert into ch_registration(tenant_id,request_id,fingerprint,outcome,child_id,score,actor) values (?,?,?,?,?,?,?)", t(p), c.requestId(), fp, outcome, child, score, p.actor());
        audit.record(p, "CHILD_HEALTH_REGISTER", "ch_child", child.toString(), PURPOSE_NAME, outcome);
        return new Registration(child, outcome, score);
    }

    // ------------------------------------------------------------------ measurements
    @Transactional
    public RecordView recordMeasurement(Principal p, UUID childId, MeasurementCommand c) {
        gate.require(p, "CHILD_HEALTH_MEASUREMENT", MEASURE);
        Check.required(childId, "childId"); Check.required(c, "command"); Check.required(c.measurementId(), "measurementId");
        Check.in(c.measurementCode(), ChildHealthRules.UNITS.keySet(), "measurementCode");
        Check.required(c.measurement(), "measurement");
        if (c.unit() == null || c.unit().isBlank()) throw reject(p, "CHILD_HEALTH_MEASUREMENT", "ch_child", childId, "UNIT_REQUIRED");
        if (c.measurementMethod() == null || c.measurementMethod().isBlank() || c.sourceEvidence() == null || c.sourceEvidence().isBlank())
            throw reject(p, "CHILD_HEALTH_MEASUREMENT", "ch_child", childId, "PROVENANCE_REQUIRED");
        Check.match(c.measurementMethod(), Check.CODE, "measurementMethod"); Check.match(c.sourceEvidence(), Check.REF, "sourceEvidence"); Check.required(c.measuredOn(), "measuredOn");
        if (c.measurement().signum() < 0 || c.measurement().compareTo(new BigDecimal("1000000")) >= 0) throw new IllegalArgumentException("Invalid measurement");
        RecordView v = record(p, childId);
        var existing = db.query("select child_id,measurement_code,measurement,unit,measurement_method,source_evidence,measured_on from ch_measurement where tenant_id=? and measurement_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class) }, t(p), c.measurementId());
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(childId) && o[1].equals(c.measurementCode()) && ((BigDecimal) o[2]).compareTo(c.measurement()) == 0 && o[3].equals(c.unit()) && o[4].equals(c.measurementMethod())
                && o[5].equals(c.sourceEvidence()) && o[6].equals(c.measuredOn())) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!ChildHealthRules.UNITS.get(c.measurementCode()).contains(c.unit())) throw reject(p, "CHILD_HEALTH_MEASUREMENT", "ch_child", childId, "UNIT_NOT_ACCEPTED");
        if (c.measuredOn().isAfter(LocalDate.now())) throw reject(p, "CHILD_HEALTH_MEASUREMENT", "ch_child", childId, "FUTURE_DATE");
        int age = ChildHealthRules.ageMonths(v.birthDate(), c.measuredOn());
        if (age < 0) throw reject(p, "CHILD_HEALTH_MEASUREMENT", "ch_child", childId, "BEFORE_BIRTH");
        db.update("insert into ch_measurement(tenant_id,measurement_id,child_id,measurement_code,measurement,unit,measurement_method,source_evidence,measured_on,age_at_event_months,actor) values (?,?,?,?,?,?,?,?,?,?,?)",
            t(p), c.measurementId(), childId, c.measurementCode(), c.measurement(), c.unit(), c.measurementMethod(), c.sourceEvidence(), c.measuredOn(), age, p.actor());
        audit.record(p, "CHILD_HEALTH_MEASUREMENT", "ch_child", childId.toString(), PURPOSE_NAME, c.measurementCode());
        return record(p, childId);
    }

    /** A different person checks the measurement against its source evidence. Only verified measurements can be evaluated or counted. */
    @Transactional
    public RecordView verifyMeasurement(Principal p, UUID childId, UUID measurementId, String decision, String reasonCode) {
        gate.require(p, "CHILD_HEALTH_VERIFY", VERIFY);
        Check.required(childId, "childId"); Check.required(measurementId, "measurementId"); Check.in(decision, VERIFY_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = record(p, childId);
        MeasurementView m = v.measurements().stream().filter(x -> x.measurementId().equals(measurementId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (m.verification() != null) {
            String prior = db.queryForObject("select reason_code from ch_measurement_verification where tenant_id=? and measurement_id=?", String.class, t(p), measurementId);
            if (m.verification().equals(decision) && reasonCode.equals(prior) && p.actor().equals(m.verifiedBy())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_VERIFIED");
        }
        if (m.actor().equals(p.actor())) throw reject(p, "CHILD_HEALTH_VERIFY", "ch_measurement", measurementId, "SELF_VERIFY");
        db.update("insert into ch_measurement_verification(tenant_id,measurement_id,decision,reason_code,actor) values (?,?,?,?,?)", t(p), measurementId, decision, reasonCode, p.actor());
        audit.record(p, "CHILD_HEALTH_VERIFY", "ch_measurement", measurementId.toString(), PURPOSE_NAME, decision);
        return record(p, childId);
    }

    // ------------------------------------------------------------------ evaluation against approved criteria
    @Transactional
    public RecordView evaluate(Principal p, UUID childId, UUID measurementId, UUID evaluationId) {
        gate.require(p, "CHILD_HEALTH_EVALUATE", EVALUATE);
        Check.required(childId, "childId"); Check.required(measurementId, "measurementId"); Check.required(evaluationId, "evaluationId");
        RecordView v = record(p, childId);
        MeasurementView m = v.measurements().stream().filter(x -> x.measurementId().equals(measurementId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        var prior = db.query("select measurement_id from ch_evaluation where tenant_id=? and evaluation_id=?", (rs, i) -> rs.getObject(1, UUID.class), t(p), evaluationId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(measurementId)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!"VERIFIED".equals(m.verification())) throw reject(p, "CHILD_HEALTH_EVALUATE", "ch_measurement", measurementId, "MEASUREMENT_NOT_VERIFIED");
        CriteriaView c = inForce(p).orElseThrow(() -> reject(p, "CHILD_HEALTH_EVALUATE", "ch_measurement", measurementId, "NO_APPROVED_CRITERIA"));
        if (!db.queryForList("select 1 from ch_evaluation where tenant_id=? and measurement_id=? and criteria_id=?", Integer.class, t(p), measurementId, c.criteriaId()).isEmpty())
            throw new FoundationExceptions.Conflict("ALREADY_EVALUATED");
        var out = ChildHealthRules.evaluate(c.rules(), m.measurementCode(), m.unit(), m.measurementMethod(), m.ageAtEventMonths(), m.measurement());
        // No unvalidated classification: when no approved rule covers this kind, unit, method and age, nothing is classified.
        if (!out.applicable()) throw reject(p, "CHILD_HEALTH_EVALUATE", "ch_measurement", measurementId, "NO_APPLICABLE_CRITERION");
        db.update("insert into ch_evaluation(tenant_id,evaluation_id,measurement_id,criteria_id,line_no,classification,actor) values (?,?,?,?,?,?,?)",
            t(p), evaluationId, measurementId, c.criteriaId(), out.lineNo(), out.classification(), p.actor());
        audit.record(p, "CHILD_HEALTH_EVALUATE", "ch_measurement", measurementId.toString(), PURPOSE_NAME, "EVALUATED");
        return record(p, childId);
    }

    // ------------------------------------------------------------------ referral follow-up and outcome
    @Transactional
    public RecordView assignReferral(Principal p, UUID childId, UUID referralId, UUID evaluationId, String referralRef, String assignee, LocalDate dueOn) {
        gate.require(p, "CHILD_HEALTH_REFERRAL_ASSIGN", REFER);
        Check.required(childId, "childId"); Check.required(referralId, "referralId"); Check.required(evaluationId, "evaluationId"); Check.match(referralRef, Check.REF, "referralRef");
        Check.match(assignee, Check.OPAQUE, "assignee"); Check.required(dueOn, "dueOn");
        RecordView v = record(p, childId);
        var existing = db.query("select evaluation_id,referral_ref,assignee,due_on from ch_referral where tenant_id=? and referral_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class) }, t(p), referralId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(evaluationId) && o[1].equals(referralRef) && o[2].equals(assignee) && o[3].equals(dueOn)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        MeasurementView m = v.measurements().stream().filter(x -> evaluationId.equals(x.evaluationId())).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (ChildHealthRules.NONE_MET.equals(m.classification())) throw reject(p, "CHILD_HEALTH_REFERRAL_ASSIGN", "ch_evaluation", evaluationId, "NO_REFERRAL_INDICATED");
        if (!db.queryForList("select 1 from ch_referral where tenant_id=? and (evaluation_id=? or referral_ref=?)", Integer.class, t(p), evaluationId, referralRef).isEmpty())
            throw new FoundationExceptions.Conflict("ALREADY_REFERRED");
        if (dueOn.isBefore(LocalDate.now())) throw reject(p, "CHILD_HEALTH_REFERRAL_ASSIGN", "ch_evaluation", evaluationId, "DUE_DATE_PAST");
        if (assignee.equals(p.actor())) throw reject(p, "CHILD_HEALTH_REFERRAL_ASSIGN", "ch_evaluation", evaluationId, "SELF_ASSIGNMENT");
        if (!hasFollowUpGrant(p, assignee)) throw reject(p, "CHILD_HEALTH_REFERRAL_ASSIGN", "ch_evaluation", evaluationId, "ASSIGNEE_NOT_AUTHORISED");
        db.update("insert into ch_referral(tenant_id,referral_id,evaluation_id,referral_ref,assignee,due_on,actor) values (?,?,?,?,?,?,?)", t(p), referralId, evaluationId, referralRef, assignee, dueOn, p.actor());
        audit.record(p, "CHILD_HEALTH_REFERRAL_ASSIGN", "ch_child", childId.toString(), PURPOSE_NAME, "ASSIGNED");
        return record(p, childId);
    }

    private boolean hasFollowUpGrant(Principal p, String subject) {
        return !db.queryForList("select 1 from access_grant g where g.tenant_id=? and g.subject=? and g.role in ('chw','assigned_clinician') and g.purpose=? and g.resource_scope='tenant' and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            Integer.class, t(p), subject, PURPOSE_NAME).isEmpty();
    }

    /** Only the assigned person records the referral outcome, once. */
    @Transactional
    public RecordView recordOutcome(Principal p, UUID childId, UUID referralId, String outcome, String reasonCode) {
        gate.require(p, "CHILD_HEALTH_REFERRAL_OUTCOME", OUTCOME);
        Check.required(childId, "childId"); Check.required(referralId, "referralId"); Check.in(outcome, OUTCOMES, "outcome"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = record(p, childId);
        ReferralView r = v.referrals().stream().filter(x -> x.referralId().equals(referralId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (r.outcome() != null) {
            String prior = db.queryForObject("select reason_code from ch_referral_outcome where tenant_id=? and referral_id=?", String.class, t(p), referralId);
            if (r.outcome().equals(outcome) && reasonCode.equals(prior) && p.actor().equals(r.outcomeBy())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_RECORDED");
        }
        if (!r.assignee().equals(p.actor())) throw reject(p, "CHILD_HEALTH_REFERRAL_OUTCOME", "ch_referral", referralId, "NOT_ASSIGNEE");
        db.update("insert into ch_referral_outcome(tenant_id,referral_id,outcome,reason_code,actor) values (?,?,?,?,?)", t(p), referralId, outcome, reasonCode, p.actor());
        audit.record(p, "CHILD_HEALTH_REFERRAL_OUTCOME", "ch_referral", referralId.toString(), PURPOSE_NAME, outcome);
        return record(p, childId);
    }

    // ------------------------------------------------------------------ reads
    @Transactional
    public RecordView detail(Principal p, UUID childId) {
        gate.require(p, "CHILD_HEALTH_READ", READ);
        RecordView v = record(p, childId);
        audit.record(p, "CHILD_HEALTH_READ", "ch_child", childId.toString(), PURPOSE_NAME, "VIEWED");
        return v;
    }

    /** Every matching record, read page by page (in-process callers); the web reads listPage. */
    @Transactional
    public Page list(Principal p, String status, LocalDate periodStart, LocalDate periodEnd, String search) {
        List<RecordView> all = new ArrayList<>();
        Page first = null; String cursor = null;
        do {
            var pg = listPage(p, status, periodStart, periodEnd, search, cursor, Keyset.MAX_SIZE);
            if (first == null) first = pg.item();
            all.addAll(pg.item().items());
            cursor = pg.nextCursor();
        } while (cursor != null);
        return new Page(all, first.asOf(), first.unverifiedMeasurements(), first.openReferrals());
    }

    /** One keyset page of the register (newest first). The counters are tenant-wide aggregates and do not depend on the page. */
    @Transactional
    public Keyset.Paged<Page> listPage(Principal p, String status, LocalDate periodStart, LocalDate periodEnd, String search, String cursor, Integer limit) {
        gate.require(p, "CHILD_HEALTH_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, Set.of("REGISTERED", "AWAITING_VERIFICATION", "SCREENED", "REFERRAL_OPEN", "REFERRAL_CLOSED"), "status");
        if (search != null && !search.isBlank()) Check.text(search, 120, "search");
        LocalDate from = periodStart == null ? LocalDate.of(1900, 1, 1) : periodStart, to = periodEnd == null ? LocalDate.now().plusDays(1) : periodEnd;
        if (from.isAfter(to)) throw new IllegalArgumentException("Invalid period");
        String like = search == null || search.isBlank() ? null : "%" + search.trim().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "") + "%";
        String st = status == null || status.isBlank() ? null : status;
        var pg = Keyset.ofIds(db, "ch_child c", "c.child_id", "c.created_at",
            " and c.created_at::date between ? and ? and (?::text is null or lower(c.family_name||' '||c.given_name) like ?) and (?::text is null or " + STATUS_SQL + " = ?)",
            t(p), new Object[] { from, to, like, like, st, st }, cursor, limit, id -> record(p, id));
        List<RecordView> items = pg.items().stream().filter(r -> st == null || r.status().equals(st)).toList();
        long unverified = db.queryForObject("select count(*) from ch_measurement m where m.tenant_id=? and not exists(select 1 from ch_measurement_verification v where v.tenant_id=m.tenant_id and v.measurement_id=m.measurement_id)", Long.class, t(p));
        long open = db.queryForObject("select count(*) from ch_referral r where r.tenant_id=? and not exists(select 1 from ch_referral_outcome o where o.tenant_id=r.tenant_id and o.referral_id=r.referral_id)", Long.class, t(p));
        return new Keyset.Paged<>(new Page(items, Instant.now(), unverified, open), pg.nextCursor());
    }

    @Transactional
    public Report report(Principal p, LocalDate periodStart, LocalDate periodEnd, String areaCode, Integer year) {
        gate.require(p, "CHILD_HEALTH_REPORT", REPORT);
        LocalDate end = periodEnd == null ? LocalDate.now() : periodEnd, start = periodStart == null ? end.minusYears(1) : periodStart;
        if (start.isAfter(end)) throw new IllegalArgumentException("Invalid period");
        if (areaCode != null && !areaCode.isBlank()) Check.match(areaCode, Check.CODE, "areaCode"); else areaCode = null;
        int refYear = year == null ? end.getYear() : year;
        long referred, completed, overdue;
        String area = areaCode;
        // One statement over the register; a child is under five while fewer than 60 whole months old on the last day of the period, as ChildHealthRules.ageMonths counts them.
        long[] n = com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.queryForObject("select count(*),count(*) filter (where c.birth_date>(?::date - interval '60 months')),count(*) filter (where m.screened),coalesce(sum(m.unverified),0) from ch_child c"
            + " left join (select x.child_id,bool_or(v.decision='VERIFIED' and x.measured_on between ? and ? and x.age_at_event_months<60) as screened,count(*) filter (where v.decision is null) as unverified from ch_measurement x"
            + " left join ch_measurement_verification v on v.tenant_id=x.tenant_id and v.measurement_id=x.measurement_id where x.tenant_id=? group by x.child_id) m on m.child_id=c.child_id where c.tenant_id=? and (?::text is null or c.area_code=?)",
            (rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4) }, end, start, end, t(p), t(p), area, area));
        long registered = n[0], underFive = n[1], screened = n[2], unverified = n[3], immunisationOverdue = immunisation.childrenOverdue(p, area);
        // Referral aggregates honour the reporting period: assignments by ch_referral.occurred_at, outcomes by ch_referral_outcome.occurred_at.
        String refFrom = " from ch_referral r join ch_evaluation e on e.tenant_id=r.tenant_id and e.evaluation_id=r.evaluation_id join ch_measurement m on m.tenant_id=e.tenant_id and m.measurement_id=e.measurement_id"
            + " join ch_child c on c.tenant_id=m.tenant_id and c.child_id=m.child_id left join ch_referral_outcome o on o.tenant_id=r.tenant_id and o.referral_id=r.referral_id"
            + " where r.tenant_id=? and (?::text is null or c.area_code=?)";
        referred = db.queryForObject("select count(*)" + refFrom + " and r.occurred_at::date between ? and ?", Long.class, t(p), areaCode, areaCode, start, end);
        completed = db.queryForObject("select count(*)" + refFrom + " and o.outcome='COMPLETED' and o.occurred_at::date between ? and ?", Long.class, t(p), areaCode, areaCode, start, end);
        overdue = db.queryForObject("select count(*)" + refFrom + " and r.occurred_at::date between ? and ? and o.referral_id is null and r.due_on < current_date", Long.class, t(p), areaCode, areaCode, start, end);
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        List<Cell> cells = List.of(ChildHealthRules.cell("CHILDREN_REGISTERED", registered, threshold), ChildHealthRules.cell("CHILDREN_UNDER_FIVE", underFive, threshold),
            ChildHealthRules.cell("CHILDREN_SCREENED", screened, threshold), ChildHealthRules.cell("REFERRALS_ASSIGNED", referred, threshold), ChildHealthRules.cell("REFERRALS_COMPLETED", completed, threshold),
            ChildHealthRules.cell("REFERRALS_OVERDUE", overdue, threshold), ChildHealthRules.cell("IMMUNISATION_OVERDUE", immunisationOverdue, threshold));
        var denominator = areaCode == null ? null : population.approvedDenominator(p.scope(), areaCode, UNDER_FIVE_BAND, "all", refYear);
        String coverage = denominator == null || cells.get(2).suppressed() ? null : String.format(Locale.ROOT, "%.1f", 100.0 * screened / denominator.population());
        String completion = referred == 0 || cells.get(3).suppressed() || cells.get(4).suppressed() ? null : String.format(Locale.ROOT, "%.1f", 100.0 * completed / referred);
        Instant watermark = db.queryForObject("select greatest((select max(created_at) from ch_child where tenant_id=?),(select max(recorded_at) from ch_measurement where tenant_id=?),(select max(occurred_at) from ch_referral_outcome where tenant_id=?))",
            (rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant(), t(p), t(p), t(p));
        Optional<CriteriaView> c = inForce(p);
        audit.record(p, "CHILD_HEALTH_REPORT", "ch_report", PROGRAMME_REF, PURPOSE_NAME, "GENERATED");
        return new Report(c.map(CriteriaView::versionLabel).orElse(null), c.map(CriteriaView::packVersion).orElse(null), start, end, areaCode, threshold, cells,
            denominator != null, denominator == null ? null : denominator.source(), denominator == null ? null : denominator.referenceYear(), coverage, completion, unverified, watermark);
    }

    /** SQL form of the derived record status (alias c = ch_child); must mirror the Java derivation in record(...). */
    private static final String STATUS_SQL = "(case"
        + " when exists(select 1 from ch_referral r join ch_evaluation e on e.tenant_id=r.tenant_id and e.evaluation_id=r.evaluation_id join ch_measurement m on m.tenant_id=e.tenant_id and m.measurement_id=e.measurement_id"
        + "  where r.tenant_id=c.tenant_id and m.child_id=c.child_id) then"
        + "  case when exists(select 1 from ch_referral r join ch_evaluation e on e.tenant_id=r.tenant_id and e.evaluation_id=r.evaluation_id join ch_measurement m on m.tenant_id=e.tenant_id and m.measurement_id=e.measurement_id"
        + "   where r.tenant_id=c.tenant_id and m.child_id=c.child_id and not exists(select 1 from ch_referral_outcome o where o.tenant_id=r.tenant_id and o.referral_id=r.referral_id)) then 'REFERRAL_OPEN' else 'REFERRAL_CLOSED' end"
        + " when exists(select 1 from ch_measurement m join ch_measurement_verification v on v.tenant_id=m.tenant_id and v.measurement_id=m.measurement_id where m.tenant_id=c.tenant_id and m.child_id=c.child_id and v.decision='VERIFIED') then 'SCREENED'"
        + " when exists(select 1 from ch_measurement m where m.tenant_id=c.tenant_id and m.child_id=c.child_id and not exists(select 1 from ch_measurement_verification v where v.tenant_id=m.tenant_id and v.measurement_id=m.measurement_id)) then 'AWAITING_VERIFICATION'"
        + " else 'REGISTERED' end)";

    private RecordView record(Principal p, UUID id) {
        var head = db.query("select family_name,given_name,birth_date,gender,area_code,immunisation_person_id,created_by,created_at from ch_child where tenant_id=? and child_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getTimestamp(8).toInstant() }, t(p), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        List<MeasurementView> ms = db.query("select m.measurement_id,m.measurement_code,m.measurement,m.unit,m.measurement_method,m.source_evidence,m.measured_on,m.age_at_event_months,m.actor,v.decision,v.actor,e.evaluation_id,e.classification,s.version_label"
            + " from ch_measurement m left join ch_measurement_verification v on v.tenant_id=m.tenant_id and v.measurement_id=m.measurement_id"
            + " left join lateral (select x.evaluation_id,x.classification,x.criteria_id from ch_evaluation x where x.tenant_id=m.tenant_id and x.measurement_id=m.measurement_id order by x.seq desc limit 1) e on true"
            + " left join ch_criteria_set s on s.tenant_id=m.tenant_id and s.criteria_id=e.criteria_id where m.tenant_id=? and m.child_id=? order by m.seq",
            (rs, i) -> new MeasurementView(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class),
                rs.getInt(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getObject(12, UUID.class), rs.getString(13), rs.getString(14)), t(p), id);
        List<ReferralView> refs = db.query("select r.referral_id,r.evaluation_id,r.referral_ref,r.assignee,r.due_on,r.actor,o.outcome,o.actor from ch_referral r join ch_evaluation e on e.tenant_id=r.tenant_id and e.evaluation_id=r.evaluation_id"
            + " join ch_measurement m on m.tenant_id=e.tenant_id and m.measurement_id=e.measurement_id left join ch_referral_outcome o on o.tenant_id=r.tenant_id and o.referral_id=r.referral_id where r.tenant_id=? and m.child_id=? order by r.seq",
            (rs, i) -> { LocalDate due = rs.getObject(5, LocalDate.class); String out = rs.getString(7);
                return new ReferralView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), due, rs.getString(6), out, rs.getString(8), out == null && due.isBefore(LocalDate.now())); }, t(p), id);
        ImmunisationStatus imm = new ImmunisationStatus(false, 0, 0, 0);
        if (h[5] != null) {
            var fu = immunisation.followUpFor(p, (UUID) h[5]).orElse(List.of());
            imm = new ImmunisationStatus(true, (int) fu.stream().filter(f -> f.status().equals("OVERDUE")).count(), (int) fu.stream().filter(f -> f.status().equals("DUE")).count(),
                (int) fu.stream().filter(f -> f.status().equals("GIVEN")).count());
        }
        // Keep in step with STATUS_SQL (used by list to filter before LIMIT).
        String status = !refs.isEmpty() ? (refs.stream().anyMatch(r -> r.outcome() == null) ? "REFERRAL_OPEN" : "REFERRAL_CLOSED")
            : ms.stream().anyMatch(m -> "VERIFIED".equals(m.verification())) ? "SCREENED" : ms.stream().anyMatch(m -> m.verification() == null) ? "AWAITING_VERIFICATION" : "REGISTERED";
        return new RecordView(id, (String) h[0], (String) h[1], (LocalDate) h[2], (String) h[3], (String) h[4], status, ms, refs, imm, (String) h[6], (Instant) h[7]);
    }
}
