package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.reporting.PopulationRules;
import com.opeshealth.medisentria.reporting.PopulationService;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-17 neglected tropical diseases, built on the shared programme engines rather than a copy of them. Rules: (1) a programme only activates a condition package that is
 * ACTIVE in the governed programme-definition engine (MS-35 PackService); it holds no case rule of its own, and once that package is no longer in force no new cohort, case or
 * event is accepted; (2) cases are episodes the shared episode engine currently counts as CONFIRMED for the package's exact code, so the confirmed disease count always comes
 * from that engine; (3) intervention cohorts (for example mass drug administration) carry AGGREGATE counts only, and their coverage uses the APPROVED population denominator
 * (MS-37 PopulationService) and VERIFIED events only: null, never zero, when no denominator is approved; (4) the person who recorded an event never verifies it; (5) everything
 * is append-only and replay-safe. Programme coverage and confirmed disease counts are reported side by side and never mixed.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NtdService {
    static final String PURPOSE_NAME = "ntd_programme";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final Set<String> COHORT_KINDS = Set.of("CASE", "INTERVENTION");
    static final Set<String> INTERVENTION_EVENTS = Set.of("SCREENED", "TREATED", "REFUSED", "ABSENT");
    static final Set<String> CASE_EVENTS = Set.of("TREATED", "FOLLOW_UP", "DISABILITY_CARE");
    static final Set<String> DECISIONS = Set.of("VERIFY", "REJECT");
    static final int MAX_COUNT = 10_000_000;
    public static final Gate.Requirement ACTIVATE = Gate.Requirement.of(Set.of("ntd_officer"), PURPOSE, false);
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("ntd_officer", "campaign_manager"), PURPOSE, false);
    public static final Gate.Requirement RECORD = Gate.Requirement.of(Set.of("ntd_officer", "campaign_manager"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("ntd_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("ntd_officer", "campaign_manager"), PURPOSE, false);

    public record EventView(UUID eventId, String kind, int peopleCount, String eventRef, LocalDate occurredOn, String recordedBy, String review, String reviewer, String reviewReason) {}
    public record CaseView(UUID caseId, UUID episodeId, String patientLink, String classification, boolean stillConfirmed, String linkedBy) {}
    public record CohortView(UUID cohortId, String kind, String cohortRef, String areaCode, String ageBand, String sex, Integer referenceYear, String registeredBy,
                             List<CaseView> cases, List<EventView> events, Long approvedDenominator, UUID denominatorVersionId, long verifiedTreated, String coveragePercent, String facilityRef) {}
    public record ProgrammeView(UUID programmeId, UUID packId, String programmeRef, String packVersion, String codeSystem, String codeVersion, String conditionCode,
                                String indicatorVersion, String status, String activatedBy, List<CohortView> cohorts) {}
    public record PackOption(UUID packId, String programmeRef, String versionLabel, String conditionCode) {}
    public record Eligible(UUID episodeId, String conditionCode, String patientLink) {}
    public record ProgrammeRow(UUID programmeId, String programmeRef, String packVersion, String conditionCode, String indicatorVersion, String status,
                               long confirmedCases, long linkedNoLongerConfirmed, long interventionCohorts, long cohortsWithoutApprovedDenominator,
                               long verifiedTreated, long unverifiedEvents, long rejectedEvents, Long approvedDenominator, String coveragePercent, long coverageAboveDenominator) {}
    public record Report(List<ProgrammeRow> programmes, long sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final PackService packs;
    private final EpisodeService episodes;
    private final PopulationService population;
    private final ProgrammeFacility facilities;
    public NtdService(JdbcTemplate db, Gate gate, AuditService audit, PackService packs, EpisodeService episodes, PopulationService population, ProgrammeFacility facilities) {
        this.facilities = facilities;
        this.db = db; this.gate = gate; this.audit = audit; this.packs = packs; this.episodes = episodes; this.population = population;
    }

    private static String percent(long n, Long d) { return d == null || d <= 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * n / d); }
    private static boolean inForce(PackService.PackView v) {
        LocalDate today = LocalDate.now();
        return "ACTIVE".equals(v.state()) && v.effectiveFrom() != null && !v.effectiveFrom().isAfter(today);
    }

    // ------------------------------------------------------------------ activation
    @Transactional
    public ProgrammeView activate(Principal p, UUID programmeId, UUID packId, String indicatorVersion) {
        gate.require(p, "NTD_ACTIVATE", ACTIVATE);
        Check.required(programmeId, "programmeId"); Check.required(packId, "packId"); Check.match(indicatorVersion, Check.CODE, "indicatorVersion");
        UUID t = p.scope().tenantId();
        var existing = db.query("select pack_id,indicator_version from ntd_programme where tenant_id=? and programme_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, programmeId);
        if (!existing.isEmpty()) {
            if (existing.getFirst()[0].equals(packId) && existing.getFirst()[1].equals(indicatorVersion)) return programme(p, programmeId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        PackService.PackView pack = packs.packFor(p, packId);
        if (!inForce(pack)) throw gate.reject(p, "NTD_ACTIVATE", "pk_pack", packId.toString(), PURPOSE_NAME, "PACK_NOT_ACTIVE");
        if (!db.queryForList("select 1 from ntd_programme where tenant_id=? and pack_id=?", Integer.class, t, packId).isEmpty()) throw new FoundationExceptions.Conflict("PROGRAMME_EXISTS");
        db.update("insert into ntd_programme(tenant_id,programme_id,pack_id,indicator_version,activated_by) values (?,?,?,?,?)", t, programmeId, packId, indicatorVersion, p.actor());
        audit.record(p, "NTD_ACTIVATE", "ntd_programme", programmeId.toString(), PURPOSE_NAME, "ACTIVE");
        return programme(p, programmeId);
    }

    /** Condition packages that are in force now and not yet activated here: what an officer may activate. */
    @Transactional(readOnly = true)
    public List<PackOption> activatable(Principal p) {
        gate.require(p, "NTD_PACKS", ACTIVATE);
        UUID t = p.scope().tenantId();
        List<PackOption> out = new ArrayList<>();
        // "In force" is derived by the pack engine, so packs are read batch by batch until enough are found; none is lost behind a cap.
        for (UUID id : ProgrammePaging.collect(db, "select k.pack_id from pk_pack k where k.tenant_id=? and not exists (select 1 from ntd_programme n where n.tenant_id=k.tenant_id and n.pack_id=k.pack_id)"
            + " order by k.created_at desc, k.pack_id limit ? offset ?", List.of(t), id -> inForce(packs.packFor(p, id)), ProgrammePaging.PAGE)) {
            var v = packs.packFor(p, id);
            out.add(new PackOption(id, v.programmeRef(), v.versionLabel(), v.diseaseCode()));
        }
        return out;
    }

    private PackService.PackView requireInForce(Principal p, String action, ProgrammeView v) {
        PackService.PackView pack = packs.packFor(p, v.packId());
        if (!inForce(pack)) throw gate.reject(p, action, "ntd_programme", v.programmeId().toString(), PURPOSE_NAME, "PACK_NOT_IN_FORCE");
        return pack;
    }

    // ------------------------------------------------------------------ cohorts
    @Transactional
    public ProgrammeView registerCohort(Principal p, UUID programmeId, UUID cohortId, String kind, String cohortRef, String areaCode, String ageBand, String sex, Integer referenceYear) {
        return registerCohort(p, programmeId, cohortId, kind, cohortRef, areaCode, ageBand, sex, referenceYear, null);
    }

    @Transactional
    public ProgrammeView registerCohort(Principal p, UUID programmeId, UUID cohortId, String kind, String cohortRef, String areaCode, String ageBand, String sex, Integer referenceYear, String facilityRef) {
        Set<String> scopes = gate.requireScopes(p, "NTD_COHORT", REGISTER);
        Check.required(programmeId, "programmeId"); Check.required(cohortId, "cohortId"); Check.in(kind, COHORT_KINDS, "kind"); Check.match(cohortRef, Check.REF, "cohortRef");
        boolean intervention = kind.equals("INTERVENTION");
        if (intervention) {
            Check.match(areaCode, Check.CODE, "areaCode");
            if (!PopulationRules.validBand(ageBand)) throw new IllegalArgumentException("Invalid ageBand");
            Check.in(sex, PopulationRules.SEXES, "sex");
            if (referenceYear == null || referenceYear < 1950 || referenceYear > 2100) throw new IllegalArgumentException("Invalid referenceYear");
        } else if (areaCode != null || ageBand != null || sex != null || referenceYear != null) throw new IllegalArgumentException("Invalid areaCode");
        UUID t = p.scope().tenantId();
        ProgrammeView v = filtered(programme(p, programmeId), scopes);
        var existing = db.query("select programme_id,kind,cohort_ref,area_code,age_band,sex,reference_year from ntd_cohort where tenant_id=? and cohort_id=?",
            (rs, i) -> Arrays.asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), (Integer) rs.getObject(7)), t, cohortId);
        if (!existing.isEmpty()) {
            if (existing.getFirst().equals(Arrays.asList(programmeId, kind, cohortRef, areaCode, ageBand, sex, referenceYear)) && Objects.equals(facilities.current(p, "ntd", cohortId), facilityRef)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        requireInForce(p, "NTD_COHORT", v);
        String fp = facilities.problem(p, scopes, facilityRef);
        if (fp != null) throw gate.reject(p, "NTD_COHORT", "ntd_cohort", cohortId.toString(), PURPOSE_NAME, fp);
        if (!db.queryForList("select 1 from ntd_cohort where tenant_id=? and programme_id=? and cohort_ref=?", Integer.class, t, programmeId, cohortRef).isEmpty()) throw new FoundationExceptions.Conflict("COHORT_EXISTS");
        db.update("insert into ntd_cohort(tenant_id,cohort_id,programme_id,kind,cohort_ref,area_code,age_band,sex,reference_year,registered_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, cohortId, programmeId, kind, cohortRef, areaCode, ageBand, sex, referenceYear, p.actor());
        if (facilityRef != null) facilities.place(p, "ntd", cohortId, facilityRef);
        audit.record(p, "NTD_COHORT", "ntd_cohort", cohortId.toString(), PURPOSE_NAME, kind);
        return filtered(programme(p, programmeId), scopes);
    }

    /** Registers a confirmed case in a CASE cohort: the episode must match the package's exact code and be CONFIRMED by the shared episode engine now. */
    @Transactional
    public ProgrammeView linkCase(Principal p, UUID programmeId, UUID cohortId, UUID caseId, UUID episodeId) {
        Set<String> scopes = gate.requireScopes(p, "NTD_CASE_LINK", REGISTER);
        Check.required(programmeId, "programmeId"); Check.required(cohortId, "cohortId"); Check.required(caseId, "caseId"); Check.required(episodeId, "episodeId");
        UUID t = p.scope().tenantId();
        ProgrammeView v = filtered(programme(p, programmeId), scopes);
        CohortView c = v.cohorts().stream().filter(x -> x.cohortId().equals(cohortId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        var existing = db.query("select cohort_id,episode_id from ntd_case where tenant_id=? and case_id=?", (rs, i) -> new UUID[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) }, t, caseId);
        if (!existing.isEmpty()) {
            if (existing.getFirst()[0].equals(cohortId) && existing.getFirst()[1].equals(episodeId)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String ref = cohortId.toString();
        if (!c.kind().equals("CASE")) throw gate.reject(p, "NTD_CASE_LINK", "ntd_cohort", ref, PURPOSE_NAME, "NOT_A_CASE_COHORT");
        requireInForce(p, "NTD_CASE_LINK", v);
        if (!db.queryForList("select 1 from ntd_case where tenant_id=? and cohort_id=? and episode_id=?", Integer.class, t, cohortId, episodeId).isEmpty()) throw new FoundationExceptions.Conflict("ALREADY_LINKED");
        var e = episodes.episodeFor(p, episodeId);
        if (!(e.codeSystem().equals(v.codeSystem()) && e.codeVersion().equals(v.codeVersion()) && e.conditionCode().equals(v.conditionCode())))
            throw gate.reject(p, "NTD_CASE_LINK", "disease_episode", episodeId.toString(), PURPOSE_NAME, "CONDITION_MISMATCH");
        if (!"CONFIRMED".equals(e.effectiveClassification())) throw gate.reject(p, "NTD_CASE_LINK", "disease_episode", episodeId.toString(), PURPOSE_NAME, "EPISODE_NOT_CONFIRMED");
        db.update("insert into ntd_case(tenant_id,case_id,cohort_id,episode_id,linked_by) values (?,?,?,?,?)", t, caseId, cohortId, episodeId, p.actor());
        audit.record(p, "NTD_CASE_LINK", "ntd_cohort", ref, PURPOSE_NAME, "LINKED");
        return filtered(programme(p, programmeId), scopes);
    }

    /** Confirmed episodes for the programme's exact condition not yet in any of its cohorts. */
    @Transactional(readOnly = true)
    public List<Eligible> eligible(Principal p, UUID programmeId) {
        gate.require(p, "NTD_ELIGIBLE", REGISTER);
        ProgrammeView v = programme(p, programmeId);
        List<Eligible> out = new ArrayList<>();
        for (var e : ProgrammePaging.confirmed(db, p.scope().tenantId(), "select e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
            + " and not exists (select 1 from ntd_case c join ntd_cohort h on h.tenant_id=c.tenant_id and h.cohort_id=c.cohort_id where c.tenant_id=e.tenant_id and c.episode_id=e.episode_id and h.programme_id=?)"
            + " order by e.opened_at desc, e.episode_id limit ? offset ?", List.of(p.scope().tenantId(), v.codeSystem(), v.codeVersion(), v.conditionCode(), programmeId))) {
            out.add(new Eligible(e.episodeId(), e.conditionCode(), e.patientLink()));
        }
        return out;
    }

    // ------------------------------------------------------------------ events
    @Transactional
    public ProgrammeView recordEvent(Principal p, UUID programmeId, UUID cohortId, UUID eventId, String kind, Integer peopleCount, String eventRef, LocalDate occurredOn) {
        Set<String> scopes = gate.requireScopes(p, "NTD_EVENT", RECORD);
        Check.required(programmeId, "programmeId"); Check.required(cohortId, "cohortId"); Check.required(eventId, "eventId"); Check.match(eventRef, Check.REF, "eventRef"); Check.required(occurredOn, "occurredOn");
        Check.required(kind, "kind");
        if (!INTERVENTION_EVENTS.contains(kind) && !CASE_EVENTS.contains(kind)) throw new IllegalArgumentException("Invalid kind");
        if (peopleCount == null || peopleCount < 0 || peopleCount > MAX_COUNT) throw new IllegalArgumentException("Invalid peopleCount");
        UUID t = p.scope().tenantId();
        ProgrammeView v = filtered(programme(p, programmeId), scopes);
        CohortView c = v.cohorts().stream().filter(x -> x.cohortId().equals(cohortId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        var existing = db.query("select cohort_id,kind,people_count,event_ref,occurred_on from ntd_event where tenant_id=? and event_id=?",
            (rs, i) -> Arrays.asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getObject(5, LocalDate.class)), t, eventId);
        if (!existing.isEmpty()) {
            if (existing.getFirst().equals(Arrays.asList(cohortId, kind, peopleCount, eventRef, occurredOn))) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String ref = cohortId.toString();
        if (!(c.kind().equals("INTERVENTION") ? INTERVENTION_EVENTS : CASE_EVENTS).contains(kind)) throw gate.reject(p, "NTD_EVENT", "ntd_cohort", ref, PURPOSE_NAME, "EVENT_KIND_NOT_FOR_COHORT");
        if (occurredOn.isAfter(LocalDate.now().plusDays(1))) throw gate.reject(p, "NTD_EVENT", "ntd_cohort", ref, PURPOSE_NAME, "FUTURE_DATE");
        requireInForce(p, "NTD_EVENT", v);
        db.update("insert into ntd_event(tenant_id,event_id,cohort_id,kind,people_count,event_ref,occurred_on,recorded_by) values (?,?,?,?,?,?,?,?)",
            t, eventId, cohortId, kind, peopleCount, eventRef, occurredOn, p.actor());
        audit.record(p, "NTD_EVENT", "ntd_cohort", ref, PURPOSE_NAME, kind);
        return filtered(programme(p, programmeId), scopes);
    }

    /** Independent verification of a recorded event. Only VERIFIED events count towards coverage and verified progress. */
    @Transactional
    public ProgrammeView reviewEvent(Principal p, UUID programmeId, UUID eventId, UUID reviewId, String decision, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "NTD_VERIFY", VERIFY);
        Check.required(programmeId, "programmeId"); Check.required(eventId, "eventId"); Check.required(reviewId, "reviewId"); Check.in(decision, DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        ProgrammeView v = filtered(programme(p, programmeId), scopes);
        EventView e = v.cohorts().stream().flatMap(c -> c.events().stream()).filter(x -> x.eventId().equals(eventId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("VERIFY") ? "VERIFIED" : "REJECTED";
        var existing = db.query("select event_id,decision,reason_code from ntd_event_review where tenant_id=? and review_id=?", (rs, i) -> Arrays.asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), t, reviewId);
        if (!existing.isEmpty()) {
            if (existing.getFirst().equals(Arrays.asList(eventId, target, reasonCode))) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (e.review() != null) throw new FoundationExceptions.Conflict("ALREADY_REVIEWED");
        if (e.recordedBy().equals(p.actor())) throw gate.reject(p, "NTD_VERIFY", "ntd_event", eventId.toString(), PURPOSE_NAME, "SELF_VERIFICATION");
        db.update("insert into ntd_event_review(tenant_id,review_id,event_id,decision,reason_code,reviewer) values (?,?,?,?,?,?)", t, reviewId, eventId, target, reasonCode, p.actor());
        audit.record(p, "NTD_VERIFY", "ntd_event", eventId.toString(), PURPOSE_NAME, target);
        return filtered(programme(p, programmeId), scopes);
    }

    // ------------------------------------------------------------------ reads
    @Transactional(readOnly = true)
    public ProgrammeView detail(Principal p, UUID programmeId) {
        Set<String> scopes = gate.requireScopes(p, "NTD_READ", READ); // binds the tenant before any read
        return filtered(programme(p, programmeId), scopes);
    }

    /** Facility scope: callers with only facility grants see the programme with just the cohorts placed at their facilities. */
    static ProgrammeView filtered(ProgrammeView v, Set<String> scopes) {
        if (scopes.contains(Gate.TENANT)) return v;
        return new ProgrammeView(v.programmeId(), v.packId(), v.programmeRef(), v.packVersion(), v.codeSystem(), v.codeVersion(), v.conditionCode(), v.indicatorVersion(), v.status(),
            v.activatedBy(), v.cohorts().stream().filter(c -> Gate.covers(scopes, c.facilityRef())).toList());
    }

    @Transactional(readOnly = true)
    public List<ProgrammeView> list(Principal p) { return list(p, 0); }

    /** One page of programmes with their cohorts and coverage. The cases and events of a cohort are read with the programme itself ({@link #detail}): a list never carries whole registers. */
    @Transactional(readOnly = true)
    public List<ProgrammeView> list(Principal p, int page) {
        Set<String> scopes = gate.requireScopes(p, "NTD_LIST", READ);
        return db.queryForList("select programme_id from ntd_programme where tenant_id=? order by created_at desc, programme_id limit ? offset ?", UUID.class, p.scope().tenantId(), ProgrammePaging.PAGE, ProgrammePaging.offset(page)).stream().map(id -> filtered(programme(p, id, false), scopes)).toList();
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        Set<String> scopes = gate.requireScopes(p, "NTD_REPORT", READ);
        UUID t = p.scope().tenantId();
        List<ProgrammeRow> rows = new ArrayList<>();
        for (UUID id : db.queryForList("select programme_id from ntd_programme where tenant_id=? order by created_at", UUID.class, t)) {
            ProgrammeView v = filtered(programme(p, id, false), scopes);
            Map<UUID, long[]> counts = counts(p, id);
            long confirmed = 0, notConfirmed = 0, cohorts = 0, noDenominator = 0, treated = 0, unverified = 0, rejected = 0, above = 0; Long denominator = null; long treatedWithDenominator = 0;
            for (CohortView c : v.cohorts()) {
                long[] n = counts.getOrDefault(c.cohortId(), new long[4]);
                confirmed += n[0]; notConfirmed += n[1]; unverified += n[2]; rejected += n[3];
                if (!c.kind().equals("INTERVENTION")) continue;
                cohorts++;
                treated += c.verifiedTreated();
                if (c.approvedDenominator() == null) { noDenominator++; continue; }
                denominator = (denominator == null ? 0 : denominator) + c.approvedDenominator();
                treatedWithDenominator += c.verifiedTreated();
                if (c.verifiedTreated() > c.approvedDenominator()) above++;
            }
            rows.add(new ProgrammeRow(id, v.programmeRef(), v.packVersion(), v.conditionCode(), v.indicatorVersion(), v.status(), confirmed, notConfirmed, cohorts, noDenominator,
                treated, unverified, rejected, denominator, percent(treatedWithDenominator, denominator), above));
        }
        Long mark = db.queryForObject("select coalesce(max(seq),0) from ntd_event where tenant_id=?", Long.class, t);
        return new Report(rows, mark == null ? 0 : mark);
    }

    /** For each cohort of a programme: cases still confirmed and no longer confirmed (from the shared episode engine), events awaiting review and rejected. */
    private Map<UUID, long[]> counts(Principal p, UUID programmeId) {
        UUID t = p.scope().tenantId();
        return com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> {
            Map<UUID, long[]> out = new HashMap<>();
            db.query("select k.cohort_id,count(*) filter (where x.effective='CONFIRMED'),count(*) filter (where x.effective is distinct from 'CONFIRMED') from ntd_case k join ntd_cohort h on h.tenant_id=k.tenant_id and h.cohort_id=k.cohort_id"
                + " join " + EpisodeService.states("select distinct a.tenant_id,a.episode_id from ntd_case a join ntd_cohort b on b.tenant_id=a.tenant_id and b.cohort_id=a.cohort_id where a.tenant_id=? and b.programme_id=?")
                + " x on x.tenant_id=k.tenant_id and x.episode_id=k.episode_id where k.tenant_id=? and h.programme_id=? group by k.cohort_id", rs -> {
                long[] n = out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new long[4]); n[0] = rs.getLong(2); n[1] = rs.getLong(3); }, t, programmeId, t, programmeId);
            db.query("select e.cohort_id,count(*) filter (where r.decision is null),count(*) filter (where r.decision='REJECTED') from ntd_event e join ntd_cohort h on h.tenant_id=e.tenant_id and h.cohort_id=e.cohort_id"
                + " left join ntd_event_review r on r.tenant_id=e.tenant_id and r.event_id=e.event_id where e.tenant_id=? and h.programme_id=? group by e.cohort_id", rs -> {
                long[] n = out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new long[4]); n[2] = rs.getLong(2); n[3] = rs.getLong(3); }, t, programmeId);
            return out;
        });
    }

    private ProgrammeView programme(Principal p, UUID id) { return programme(p, id, true); }

    /** full: with the cases and events of every cohort; without them the counts and the coverage are the same. */
    private ProgrammeView programme(Principal p, UUID id, boolean full) {
        UUID t = p.scope().tenantId();
        var head = db.query("select pack_id,indicator_version,activated_by from ntd_programme where tenant_id=? and programme_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        UUID packId = (UUID) head.getFirst()[0];
        PackService.PackView pack = packs.packFor(p, packId);
        List<CohortView> cohorts = new ArrayList<>();
        var cohortRows = db.query("select cohort_id,kind,cohort_ref,area_code,age_band,sex,reference_year,registered_by from ntd_cohort where tenant_id=? and programme_id=? order by created_at,cohort_id",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7), rs.getString(8) }, t, id);
        Map<UUID, List<CaseView>> casesOf = new HashMap<>();
        Map<UUID, List<EventView>> eventsOf = new HashMap<>();
        Map<UUID, Long> treatedOf = new HashMap<>();
        Map<UUID, String> placedAt = new HashMap<>();
        String mine = " join ntd_cohort h on h.tenant_id=k.tenant_id and h.cohort_id=k.cohort_id";
        db.query("select k.cohort_id,sum(k.people_count) from ntd_event k" + mine + " join ntd_event_review r on r.tenant_id=k.tenant_id and r.event_id=k.event_id and r.decision='VERIFIED' where k.tenant_id=? and h.programme_id=? and k.kind='TREATED' group by k.cohort_id",
            rs -> { treatedOf.put(rs.getObject(1, UUID.class), rs.getLong(2)); }, t, id);
        db.query("select distinct on (f.record_id) f.record_id,f.facility_ref from programme_record_facility f join ntd_cohort h on h.tenant_id=f.tenant_id and h.cohort_id=f.record_id where f.tenant_id=? and f.programme='ntd' and h.programme_id=? order by f.record_id,f.seq desc",
            rs -> { placedAt.put(rs.getObject(1, UUID.class), rs.getString(2)); }, t, id);
        if (full) {
            db.query("select k.cohort_id,k.case_id,k.episode_id,e.patient_link,x.effective,k.linked_by from ntd_case k" + mine + " join disease_episode e on e.tenant_id=k.tenant_id and e.episode_id=k.episode_id join "
                + EpisodeService.states("select distinct a.tenant_id,a.episode_id from ntd_case a join ntd_cohort b on b.tenant_id=a.tenant_id and b.cohort_id=a.cohort_id where a.tenant_id=? and b.programme_id=?")
                + " x on x.tenant_id=k.tenant_id and x.episode_id=k.episode_id where k.tenant_id=? and h.programme_id=? order by k.created_at,k.case_id", rs -> {
                casesOf.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new CaseView(rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), "CONFIRMED".equals(rs.getString(5)), rs.getString(6))); }, t, id, t, id);
            db.query("select k.cohort_id,k.event_id,k.kind,k.people_count,k.event_ref,k.occurred_on,k.recorded_by,r.decision,r.reviewer,r.reason_code from ntd_event k" + mine
                + " left join ntd_event_review r on r.tenant_id=k.tenant_id and r.event_id=k.event_id where k.tenant_id=? and h.programme_id=? order by k.seq", rs -> {
                eventsOf.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new EventView(rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4), rs.getString(5), rs.getObject(6, LocalDate.class), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10))); }, t, id);
        }
        Map<List<Object>, Optional<PopulationService.Denominator>> denominators = new HashMap<>();
        for (Object[] c : cohortRows) {
            UUID cid = (UUID) c[0];
            List<CaseView> cases = casesOf.getOrDefault(cid, List.of());
            List<EventView> events = eventsOf.getOrDefault(cid, List.of());
            long verifiedTreated = treatedOf.getOrDefault(cid, 0L);
            Long denominator = null; UUID denominatorVersion = null;
            if (c[1].equals("INTERVENTION")) {
                var d = denominators.computeIfAbsent(Arrays.asList(c[3], c[4], c[5], c[6]), k -> Optional.ofNullable(population.approvedDenominator(p.scope(), (String) c[3], (String) c[4], (String) c[5], (Integer) c[6]))).orElse(null);
                if (d != null) { denominator = d.population(); denominatorVersion = d.versionId(); }
            }
            cohorts.add(new CohortView(cid, (String) c[1], (String) c[2], (String) c[3], (String) c[4], (String) c[5], (Integer) c[6], (String) c[7], cases, events,
                denominator, denominatorVersion, verifiedTreated, percent(verifiedTreated, denominator), placedAt.get(cid)));
        }
        String status = inForce(pack) ? "ACTIVE" : "PACK_NOT_IN_FORCE";
        return new ProgrammeView(id, packId, pack.programmeRef(), pack.versionLabel(), pack.codeSystem(), pack.codeVersion(), pack.diseaseCode(), (String) head.getFirst()[1], status,
            (String) head.getFirst()[2], cohorts);
    }

    /** Aggregate CSV of the programme report (one row per programme); audited as an export. No case-level data leaves. */
    @Transactional
    public String exportCsv(Principal p) {
        Report r = report(p);
        List<List<Object>> rows = new ArrayList<>();
        for (ProgrammeRow x : r.programmes()) rows.add(Arrays.asList(x.programmeRef(), x.packVersion(), x.conditionCode(), x.indicatorVersion(), x.status(), x.confirmedCases(),
            x.linkedNoLongerConfirmed(), x.interventionCohorts(), x.cohortsWithoutApprovedDenominator(), x.verifiedTreated(), x.unverifiedEvents(), x.rejectedEvents(),
            x.approvedDenominator(), x.coveragePercent(), x.coverageAboveDenominator()));
        audit.record(p, "NTD_EXPORT", "ntd_report", "ntd", PURPOSE_NAME, "EXPORTED");
        return ProgrammeCsv.of(List.of("programmeRef", "packVersion", "conditionCode", "indicatorVersion", "status", "confirmedCases", "linkedNoLongerConfirmed",
            "interventionCohorts", "cohortsWithoutApprovedDenominator", "verifiedTreated", "unverifiedEvents", "rejectedEvents", "approvedDenominator", "coveragePercent",
            "coverageAboveDenominator"), rows);
    }

    /** Facilities the caller may choose when placing a record; same grants as placing one. */
    @Transactional(readOnly = true)
    public List<ProgrammeFacility.Option> facilityOptions(Principal p, int page) {
        return facilities.options(p, gate.requireScopes(p, "NTD_FACILITIES", REGISTER), page);
    }
}
