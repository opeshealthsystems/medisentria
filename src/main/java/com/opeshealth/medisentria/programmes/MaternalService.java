package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher;
import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.Person;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.PackService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-19 maternal and neonatal health (MaternalProgrammeEpisode). Binding reuse decisions: one shared governed programme engine, so the programme
 * definition is the MS-35 pack ACTIVE for programme "maternal" and an episode keeps that pack version; people (mother and newborn) are registered
 * through the adapted HealthCore Fellegi-Sunter matcher exactly as MS-11 does; the HealthCore iCCM triage algorithm is excluded (clinical content).
 * Invariants: mother-child identity is never assumed (a newborn link carries source evidence and counts only once a different person verifies it);
 * pregnancy dates are never assumed or derived (an expected delivery date is stored only with its stated basis, otherwise it is shown as unknown);
 * an episode is approved by a different person before services are tracked; a service event counts only once a different person verifies it;
 * the report withholds small cells; every action needs the maternal_health purpose. Everything is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MaternalService {
    static final String PURPOSE_NAME = "maternal_health";
    static final String PROGRAMME_REF = "maternal";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final int SUPPRESSION_THRESHOLD = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;
    static final Map<String, Set<String>> OUTCOMES = Map.of(
        "ANC_VISIT", Set.of("ATTENDED"),
        "DELIVERY", Set.of("LIVE_BIRTH", "STILLBIRTH"),
        "POSTNATAL_MOTHER", Set.of("SEEN", "MATERNAL_DEATH"),
        "POSTNATAL_NEWBORN", Set.of("SEEN", "NEONATAL_DEATH"));
    static final Set<String> BASES = Set.of("ULTRASOUND", "LMP_REPORTED", "CLINICAL_ESTIMATE");
    static final Set<String> EPISODE_DECISIONS = Set.of("APPROVED", "REJECTED");
    static final Set<String> REVIEW_DECISIONS = Set.of("VERIFIED", "REJECTED");
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("midwife", "maternal_officer"), PURPOSE, false);
    public static final Gate.Requirement RECORD = Gate.Requirement.of(Set.of("midwife"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("maternal_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("midwife", "maternal_officer"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("maternal_officer", "privacy_officer"), PURPOSE, false);

    public record PersonCommand(UUID requestId, String familyName, String givenName, LocalDate birthDate, String gender, String phone) {}
    public record PersonDecision(String type, UUID targetPersonId, String reasonCode) {}
    public record Candidate(UUID personId, double score, String classification, String familyName, String givenName, LocalDate birthDate) {}
    public record Registration(UUID personId, String outcome, double score) {}
    public record EpisodeCommand(UUID episodeId, UUID motherId, String episodeRef, LocalDate expectedDelivery, String expectedDeliveryBasis, UUID facilityRef) {
        public EpisodeCommand(UUID episodeId, UUID motherId, String episodeRef, LocalDate expectedDelivery, String expectedDeliveryBasis) { this(episodeId, motherId, episodeRef, expectedDelivery, expectedDeliveryBasis, null); }
    }
    public record LinkView(UUID linkId, UUID newbornId, String newbornName, LocalDate newbornBirthDate, String evidenceRef, String proposedBy, String review, String reviewedBy) {}
    public record EventView(UUID eventId, String serviceCode, String visitRef, UUID newbornId, String outcome, Instant eventTime, String actor, String verification, String verifiedBy) {}
    public record ReferralView(UUID referralId, String reasonCode, String destinationRef, String actor, Instant occurredAt) {}
    public record EpisodeView(UUID episodeId, String episodeRef, UUID motherId, String motherName, String programmeRef, UUID packId, String definitionVersion,
                              String state, LocalDate expectedDelivery, String expectedDeliveryBasis, String proposedBy, String decidedBy,
                              List<LinkView> newbornLinks, List<EventView> events, List<ReferralView> referrals, List<String> exceptions, UUID facilityRef) {}
    public record Cell(String indicator, Long value, boolean suppressed) {}
    public record Report(String programmeRef, String definitionVersion, int suppressionThreshold, List<Cell> indicators, long unverifiedEvents,
                         long unverifiedNewbornLinks, long referrals, long expectedDeliveryUnknown, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final PackService packs;
    public MaternalService(JdbcTemplate db, Gate gate, AuditService audit, PackService packs) { this.db = db; this.gate = gate; this.audit = audit; this.packs = packs; }

    private RuntimeException reject(Principal p, String action, String type, Object id, String reason) {
        return gate.reject(p, action, type, String.valueOf(id), PURPOSE_NAME, reason);
    }

    // ------------------------------------------------------------------ people (HealthCore matcher, as MS-11)
    private static final double CANDIDATE_FLOOR = 0.68;

    private List<Candidate> candidates(Principal p, PersonCommand c) {
        String key = FellegiSunterMatcher.phoneticKey(c.familyName());
        var rows = db.query("select person_id,family_name,given_name,birth_date,gender,phone from mn_person where tenant_id=? and (family_key=? or birth_date=?) limit 500",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), new Person(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6)) },
            p.scope().tenantId(), key, c.birthDate());
        List<Candidate> out = new ArrayList<>();
        for (Object[] r : rows) {
            Person o = (Person) r[1];
            double s = FellegiSunterMatcher.score(c.familyName(), c.givenName(), c.birthDate(), c.gender(), c.phone(), o);
            if (s >= CANDIDATE_FLOOR) out.add(new Candidate((UUID) r[0], s, FellegiSunterMatcher.classify(s), o.familyName(), o.givenName(), o.birthDate()));
        }
        out.sort(Comparator.comparingDouble(Candidate::score).reversed());
        return out;
    }

    private static void validate(PersonCommand c) {
        Check.required(c, "command"); Check.required(c.requestId(), "requestId"); Check.text(c.familyName(), 120, "familyName"); Check.text(c.givenName(), 120, "givenName");
        Check.required(c.birthDate(), "birthDate"); Check.in(c.gender() == null ? null : c.gender().toLowerCase(Locale.ROOT), Set.of("female", "male", "other", "unknown"), "gender");
        if (c.phone() != null && !c.phone().isBlank() && !c.phone().matches("[0-9+ ]{6,20}")) throw new IllegalArgumentException("Invalid phone");
        if (c.birthDate().isAfter(LocalDate.now().plusDays(1)) || c.birthDate().isBefore(LocalDate.of(1900, 1, 1))) throw new IllegalArgumentException("Invalid birthDate");
    }
    private static String fingerprint(PersonCommand c) {
        String s = String.join("|", c.familyName().trim().toLowerCase(Locale.ROOT), c.givenName().trim().toLowerCase(Locale.ROOT), c.birthDate().toString(), c.gender().toLowerCase(Locale.ROOT), c.phone() == null ? "" : c.phone().trim());
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Possible matches for these details. The details travel in a request body, never in a URL. */
    @Transactional
    public List<Candidate> findCandidates(Principal p, PersonCommand c) {
        gate.requireScoped(p, "MATERNAL_PERSON_CANDIDATES", REGISTER); // identity deduplication is tenant-level
        validate(c);
        return candidates(p, c);
    }

    @Transactional
    public Registration registerPerson(Principal p, PersonCommand c, PersonDecision decision) {
        gate.requireScoped(p, "MATERNAL_PERSON_REGISTER", REGISTER); // identity deduplication is tenant-level
        validate(c);
        String fp = fingerprint(c);
        var prior = db.query("select fingerprint,outcome,person_id,score from mn_registration where tenant_id=? and request_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getDouble(4) }, p.scope().tenantId(), c.requestId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (!o[0].equals(fp)) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
            return new Registration((UUID) o[2], (String) o[1], (Double) o[3]);
        }
        List<Candidate> found = candidates(p, c);
        String outcome; UUID person; String decisionType = "NONE", reason = null; double score = found.isEmpty() ? 0.0 : found.getFirst().score();
        if (decision != null) {
            gate.require(p, "MATERNAL_PERSON_REVIEW", REVIEW); // a human decision about identity needs the reviewing role
            Check.in(decision.type(), Set.of("SAME", "DIFFERENT"), "decision"); Check.match(decision.reasonCode(), Check.CODE, "reasonCode");
            decisionType = decision.type(); reason = decision.reasonCode();
            if (decision.type().equals("SAME")) {
                Check.required(decision.targetPersonId(), "targetPersonId");
                var hit = found.stream().filter(x -> x.personId().equals(decision.targetPersonId())).findFirst();
                if (hit.isEmpty()) throw reject(p, "MATERNAL_PERSON_REGISTER", "mn_person", decision.targetPersonId(), "NOT_A_CANDIDATE");
                outcome = "MATCHED"; person = hit.get().personId(); score = hit.get().score();
            } else { outcome = "CREATED"; person = null; }
        } else {
            List<Candidate> strong = found.stream().filter(x -> x.classification().equals("AUTO_MATCH")).toList();
            if (strong.size() > 1) throw reject(p, "MATERNAL_PERSON_REGISTER", "mn_person", c.requestId(), "AMBIGUOUS_PERSON");
            if (strong.size() == 1) { outcome = "MATCHED"; person = strong.getFirst().personId(); score = strong.getFirst().score(); }
            else if (!found.isEmpty()) throw reject(p, "MATERNAL_PERSON_REGISTER", "mn_person", c.requestId(), "POSSIBLE_DUPLICATE_PERSON");
            else { outcome = "CREATED"; person = null; }
        }
        if (person == null) {
            person = UUID.randomUUID();
            db.update("insert into mn_person(tenant_id,person_id,family_name,given_name,birth_date,gender,phone,family_key,created_by) values (?,?,?,?,?,?,?,?,?)",
                p.scope().tenantId(), person, c.familyName().trim(), c.givenName().trim(), c.birthDate(), c.gender().toLowerCase(Locale.ROOT), c.phone() == null || c.phone().isBlank() ? null : c.phone().trim(),
                FellegiSunterMatcher.phoneticKey(c.familyName()), p.actor());
        }
        db.update("insert into mn_registration(tenant_id,request_id,fingerprint,outcome,person_id,score,decision,reason_code,actor) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.requestId(), fp, outcome, person, score, decisionType, reason, p.actor());
        audit.record(p, "MATERNAL_PERSON_REGISTER", "mn_person", person.toString(), PURPOSE_NAME, outcome);
        return new Registration(person, outcome, score);
    }

    private String personName(Principal p, UUID id) {
        var r = db.query("select given_name||' '||family_name from mn_person where tenant_id=? and person_id=?", (rs, i) -> rs.getString(1), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    // ------------------------------------------------------------------ episodes
    @Transactional
    public EpisodeView openEpisode(Principal p, EpisodeCommand c) {
        Set<UUID> scope = gate.requireScoped(p, "MATERNAL_EPISODE_OPEN", RECORD);
        Check.required(c, "command"); Check.required(c.episodeId(), "episodeId"); Check.required(c.motherId(), "motherId"); Check.match(c.episodeRef(), Check.REF, "episodeRef");
        if ((c.expectedDelivery() == null) != (c.expectedDeliveryBasis() == null)) throw new IllegalArgumentException("expectedDelivery and expectedDeliveryBasis go together");
        if (c.expectedDeliveryBasis() != null) Check.in(c.expectedDeliveryBasis(), BASES, "expectedDeliveryBasis");
        var byId = db.query("select mother_id,episode_ref,expected_delivery,expected_delivery_basis,facility_ref from mn_episode where tenant_id=? and episode_id=?",
            (rs, i) -> Arrays.asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4), rs.getObject(5, UUID.class)), p.scope().tenantId(), c.episodeId());
        if (!byId.isEmpty()) {
            if (byId.getFirst().equals(Arrays.asList(c.motherId(), c.episodeRef(), c.expectedDelivery(), c.expectedDeliveryBasis(), c.facilityRef()))) {
                if (scope != null && !scope.contains(c.facilityRef())) throw gate.outOfScope(p, "MATERNAL_EPISODE_OPEN", "mn_episode", c.episodeId().toString(), PURPOSE_NAME);
                return episode(p, c.episodeId());
            }
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        personName(p, c.motherId());
        if (!db.queryForList("select 1 from mn_episode where tenant_id=? and episode_ref=?", Integer.class, p.scope().tenantId(), c.episodeRef()).isEmpty())
            throw new FoundationExceptions.Conflict("EPISODE_REF_IN_USE");
        for (UUID other : db.queryForList("select episode_id from mn_episode where tenant_id=? and mother_id=?", UUID.class, p.scope().tenantId(), c.motherId())) {
            String st = state(p, other);
            if (st.equals("PROPOSED") || st.equals("APPROVED")) throw reject(p, "MATERNAL_EPISODE_OPEN", "mn_person", c.motherId(), "OPEN_EPISODE_EXISTS");
        }
        if (scope != null && (c.facilityRef() == null || !scope.contains(c.facilityRef()))) throw reject(p, "MATERNAL_EPISODE_OPEN", "mn_episode", c.episodeId(), "FACILITY_OUT_OF_SCOPE");
        if (c.facilityRef() != null && !com.opeshealth.medisentria.foundation.facility.FacilityEligibility.eligible(db, p.scope().tenantId(), c.facilityRef()))
            throw reject(p, "MATERNAL_EPISODE_OPEN", "mn_episode", c.episodeId(), "FACILITY_NOT_ACTIVE");
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        if (pack == null) throw reject(p, "MATERNAL_EPISODE_OPEN", "mn_episode", c.episodeId(), "NO_ACTIVE_PACK");
        db.update("insert into mn_episode(tenant_id,episode_id,mother_id,pack_id,episode_ref,expected_delivery,expected_delivery_basis,proposed_by,facility_ref) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.episodeId(), c.motherId(), pack.packId(), c.episodeRef(), c.expectedDelivery(), c.expectedDeliveryBasis(), p.actor(), c.facilityRef());
        audit.record(p, "MATERNAL_EPISODE_OPEN", "mn_episode", c.episodeId().toString(), PURPOSE_NAME, "PROPOSED");
        return episode(p, c.episodeId());
    }

    /** A different person approves or rejects the proposed episode; closing needs an approved episode. */
    @Transactional
    public EpisodeView decideEpisode(Principal p, UUID episodeId, String decision, String reasonCode) {
        scopedEpisode(p, "MATERNAL_EPISODE_DECIDE", REVIEW, episodeId);
        Check.required(episodeId, "episodeId"); Check.in(decision, Set.of("APPROVED", "REJECTED", "CLOSED"), "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EpisodeView v = episode(p, episodeId);
        String current = v.state();
        if (current.equals(decision)) {
            var last = db.query("select reason_code,actor from mn_episode_event where tenant_id=? and episode_id=? order by seq desc limit 1", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), episodeId);
            if (!last.isEmpty() && last.getFirst()[0].equals(reasonCode) && last.getFirst()[1].equals(p.actor())) return v;
        }
        boolean allowed = EPISODE_DECISIONS.contains(decision) ? current.equals("PROPOSED") : current.equals("APPROVED");
        if (!allowed) throw reject(p, "MATERNAL_EPISODE_DECIDE", "mn_episode", episodeId, "INVALID_TRANSITION");
        if (v.proposedBy().equals(p.actor())) throw reject(p, "MATERNAL_EPISODE_DECIDE", "mn_episode", episodeId, "SELF_APPROVAL");
        db.update("insert into mn_episode_event(tenant_id,episode_id,state,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), episodeId, decision, reasonCode, p.actor());
        audit.record(p, "MATERNAL_EPISODE_DECIDE", "mn_episode", episodeId.toString(), PURPOSE_NAME, decision);
        return episode(p, episodeId);
    }

    // ------------------------------------------------------------------ newborn link
    @Transactional
    public EpisodeView proposeNewbornLink(Principal p, UUID episodeId, UUID linkId, UUID newbornId, String evidenceRef) {
        scopedEpisode(p, "MATERNAL_NEWBORN_LINK", RECORD, episodeId);
        Check.required(episodeId, "episodeId"); Check.required(linkId, "linkId"); Check.required(newbornId, "newbornId"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        EpisodeView v = episode(p, episodeId);
        var prior = db.query("select episode_id,newborn_id,evidence_ref from mn_newborn_link where tenant_id=? and link_id=?",
            (rs, i) -> Arrays.<Object>asList(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)), p.scope().tenantId(), linkId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(Arrays.<Object>asList(episodeId, newbornId, evidenceRef))) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        personName(p, newbornId);
        if (!v.state().equals("APPROVED")) throw reject(p, "MATERNAL_NEWBORN_LINK", "mn_episode", episodeId, "EPISODE_NOT_APPROVED");
        // A newborn has at most one live (unreviewed or verified) link; rejected links stay as append-only evidence and do not block a replacement.
        // Enforced here under a per-newborn advisory lock because the rejection lives in the review table, out of reach of a partial unique index.
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "mn_newborn_link:" + p.scope().tenantId() + ":" + newbornId);
        if (newbornId.equals(v.motherId())) throw reject(p, "MATERNAL_NEWBORN_LINK", "mn_episode", episodeId, "SAME_PERSON");
        if (!db.queryForList("select 1 from mn_newborn_link l where l.tenant_id=? and l.newborn_id=? and not exists (select 1 from mn_newborn_link_review r where r.tenant_id=l.tenant_id and r.link_id=l.link_id and r.decision='REJECTED')",
            Integer.class, p.scope().tenantId(), newbornId).isEmpty())
            throw reject(p, "MATERNAL_NEWBORN_LINK", "mn_episode", episodeId, "NEWBORN_ALREADY_LINKED");
        db.update("insert into mn_newborn_link(tenant_id,link_id,episode_id,newborn_id,evidence_ref,proposed_by) values (?,?,?,?,?,?)", p.scope().tenantId(), linkId, episodeId, newbornId, evidenceRef, p.actor());
        audit.record(p, "MATERNAL_NEWBORN_LINK", "mn_episode", episodeId.toString(), PURPOSE_NAME, "PROPOSED");
        return episode(p, episodeId);
    }

    @Transactional
    public EpisodeView reviewNewbornLink(Principal p, UUID episodeId, UUID linkId, String decision, String reasonCode) {
        scopedEpisode(p, "MATERNAL_NEWBORN_REVIEW", REVIEW, episodeId);
        Check.required(episodeId, "episodeId"); Check.required(linkId, "linkId"); Check.in(decision, REVIEW_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EpisodeView v = episode(p, episodeId);
        LinkView l = v.newbornLinks().stream().filter(x -> x.linkId().equals(linkId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (l.review() != null) {
            String prior = db.queryForObject("select reason_code from mn_newborn_link_review where tenant_id=? and link_id=?", String.class, p.scope().tenantId(), linkId);
            if (l.review().equals(decision) && reasonCode.equals(prior) && p.actor().equals(l.reviewedBy())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_REVIEWED");
        }
        if (l.proposedBy().equals(p.actor())) throw reject(p, "MATERNAL_NEWBORN_REVIEW", "mn_newborn_link", linkId, "SELF_VERIFY");
        db.update("insert into mn_newborn_link_review(tenant_id,link_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), linkId, decision, reasonCode, p.actor());
        audit.record(p, "MATERNAL_NEWBORN_REVIEW", "mn_newborn_link", linkId.toString(), PURPOSE_NAME, decision);
        return episode(p, episodeId);
    }

    // ------------------------------------------------------------------ service events
    @Transactional
    public EpisodeView recordEvent(Principal p, UUID episodeId, UUID eventId, String serviceCode, String visitRef, UUID newbornId, String outcome, Instant eventTime) {
        scopedEpisode(p, "MATERNAL_EVENT", RECORD, episodeId);
        Check.required(episodeId, "episodeId"); Check.required(eventId, "eventId"); Check.in(serviceCode, OUTCOMES.keySet(), "serviceCode");
        Check.match(visitRef, Check.REF, "visitRef"); Check.in(outcome, OUTCOMES.get(serviceCode), "outcome"); Check.required(eventTime, "eventTime");
        // PostgreSQL keeps microseconds and rounds anything finer; store and compare exactly that, so an identical replay is never seen as different.
        eventTime = eventTime.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (serviceCode.equals("POSTNATAL_NEWBORN") != (newbornId != null)) throw new IllegalArgumentException("newbornId is required for, and only for, newborn postnatal care");
        EpisodeView v = episode(p, episodeId);
        var existing = db.query("select episode_id,service_code,visit_ref,newborn_id,outcome,event_time from mn_service_event where tenant_id=? and event_id=?",
            (rs, i) -> Arrays.<Object>asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getTimestamp(6).toInstant().toEpochMilli()), p.scope().tenantId(), eventId);
        if (!existing.isEmpty()) {
            if (existing.getFirst().equals(Arrays.<Object>asList(episodeId, serviceCode, visitRef, newbornId, outcome, eventTime.toEpochMilli()))) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!v.state().equals("APPROVED")) throw reject(p, "MATERNAL_EVENT", "mn_episode", episodeId, "EPISODE_NOT_APPROVED");
        if (eventTime.isAfter(Instant.now().plusSeconds(300))) throw reject(p, "MATERNAL_EVENT", "mn_episode", episodeId, "FUTURE_DATE");
        if (newbornId != null && v.newbornLinks().stream().noneMatch(l -> l.newbornId().equals(newbornId) && "VERIFIED".equals(l.review())))
            throw reject(p, "MATERNAL_EVENT", "mn_episode", episodeId, "NEWBORN_LINK_NOT_VERIFIED");
        db.update("insert into mn_service_event(tenant_id,event_id,episode_id,service_code,visit_ref,newborn_id,outcome,event_time,actor) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), eventId, episodeId, serviceCode, visitRef, newbornId, outcome, java.sql.Timestamp.from(eventTime), p.actor());
        audit.record(p, "MATERNAL_EVENT", "mn_episode", episodeId.toString(), PURPOSE_NAME, serviceCode);
        return episode(p, episodeId);
    }

    /** A different person checks the service event against its source. Only verified events count in indicators. */
    @Transactional
    public EpisodeView verifyEvent(Principal p, UUID episodeId, UUID eventId, String decision, String reasonCode) {
        scopedEpisode(p, "MATERNAL_EVENT_VERIFY", REVIEW, episodeId);
        Check.required(episodeId, "episodeId"); Check.required(eventId, "eventId"); Check.in(decision, REVIEW_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EpisodeView v = episode(p, episodeId);
        EventView e = v.events().stream().filter(x -> x.eventId().equals(eventId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (e.verification() != null) {
            String prior = db.queryForObject("select reason_code from mn_service_verification where tenant_id=? and event_id=?", String.class, p.scope().tenantId(), eventId);
            if (e.verification().equals(decision) && reasonCode.equals(prior) && p.actor().equals(e.verifiedBy())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_VERIFIED");
        }
        if (e.actor().equals(p.actor())) throw reject(p, "MATERNAL_EVENT_VERIFY", "mn_service_event", eventId, "SELF_VERIFY");
        db.update("insert into mn_service_verification(tenant_id,event_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), eventId, decision, reasonCode, p.actor());
        audit.record(p, "MATERNAL_EVENT_VERIFY", "mn_service_event", eventId.toString(), PURPOSE_NAME, decision);
        return episode(p, episodeId);
    }

    // ------------------------------------------------------------------ referral
    @Transactional
    public EpisodeView refer(Principal p, UUID episodeId, UUID referralId, String reasonCode, String destinationRef) {
        scopedEpisode(p, "MATERNAL_REFERRAL", READ, episodeId);
        Check.required(episodeId, "episodeId"); Check.required(referralId, "referralId"); Check.match(reasonCode, Check.CODE, "reasonCode"); Check.match(destinationRef, Check.REF, "destinationRef");
        EpisodeView v = episode(p, episodeId);
        var prior = db.query("select episode_id,reason_code,destination_ref from mn_referral where tenant_id=? and referral_id=?",
            (rs, i) -> Arrays.<Object>asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), p.scope().tenantId(), referralId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(Arrays.<Object>asList(episodeId, reasonCode, destinationRef))) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!v.state().equals("APPROVED")) throw reject(p, "MATERNAL_REFERRAL", "mn_episode", episodeId, "EPISODE_NOT_APPROVED");
        db.update("insert into mn_referral(tenant_id,referral_id,episode_id,reason_code,destination_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), referralId, episodeId, reasonCode, destinationRef, p.actor());
        audit.record(p, "MATERNAL_REFERRAL", "mn_episode", episodeId.toString(), PURPOSE_NAME, "REFERRED");
        return episode(p, episodeId);
    }

    // ------------------------------------------------------------------ reads
    @Transactional
    public EpisodeView detail(Principal p, UUID episodeId) { scopedEpisode(p, "MATERNAL_READ", READ, episodeId); return episode(p, episodeId); }

    /** Authorises an episode-level action: a tenant-wide grant, or a facility-scope grant covering the episode's facility (otherwise: not found). */
    private void scopedEpisode(Principal p, String action, Gate.Requirement r, UUID episodeId) {
        Set<UUID> facilities = gate.requireScoped(p, action, r);
        if (facilities == null) return;
        var f = db.query("select facility_ref from mn_episode where tenant_id=? and episode_id=?", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), episodeId);
        if (f.isEmpty()) throw new FoundationExceptions.Missing();
        if (f.getFirst() == null || !facilities.contains(f.getFirst())) throw gate.outOfScope(p, action, "mn_episode", episodeId.toString(), PURPOSE_NAME);
    }
    private static UUID[] facilityArray(Set<UUID> facilities) { return facilities == null ? null : facilities.toArray(UUID[]::new); }

    private static final String STATE = "coalesce((select s.state from mn_episode_event s where s.tenant_id=mn_episode.tenant_id and s.episode_id=mn_episode.episode_id order by s.seq desc limit 1),'PROPOSED')";
    private static final String NARROWED = " and (?::text is null or (?='DECIDE' and " + STATE + "='PROPOSED') or (?='IN' and " + STATE + "='APPROVED') or (?='END' and " + STATE + " in ('CLOSED','REJECTED'))"
        + " or (?='CHECK' and (exists (select 1 from mn_service_event e where e.tenant_id=mn_episode.tenant_id and e.episode_id=mn_episode.episode_id and not exists (select 1 from mn_service_verification v where v.tenant_id=e.tenant_id and v.event_id=e.event_id))"
        + " or exists (select 1 from mn_newborn_link l where l.tenant_id=mn_episode.tenant_id and l.episode_id=mn_episode.episode_id and not exists (select 1 from mn_newborn_link_review q where q.tenant_id=l.tenant_id and q.link_id=l.link_id)))))"
        + " and (?::text is null or lower(episode_ref) like ?)";

    /** Every episode the caller may see, read page by page; the web reads listPage. */
    @Transactional
    public List<EpisodeView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional
    public Keyset.Page<EpisodeView> listPage(Principal p, String cursor, Integer limit) { return listPage(p, cursor, limit, null, null); }

    /** The working list narrowed in SQL before the page cut: DECIDE = awaiting approval, CHECK = services or newborn links to check, IN = approved, END = closed or rejected; search = part of the reference (a name is never asked for in an address). */
    @Transactional
    public Keyset.Page<EpisodeView> listPage(Principal p, String cursor, Integer limit, String show, String search) {
        String w = show == null || show.isBlank() ? null : show, like = ProgrammePaging.like(search);
        if (w != null) Check.in(w, Set.of("DECIDE", "CHECK", "IN", "END"), "show");
        UUID[] fac = facilityArray(gate.requireScoped(p, "MATERNAL_LIST", READ));
        // The facility predicate runs in SQL before the page cut.
        return Keyset.ofIds(db, "mn_episode", "episode_id", "created_at", " and (?::uuid[] is null or facility_ref = any(?::uuid[]))" + NARROWED, p.scope().tenantId(), new Object[] { fac, fac, w, w, w, w, w, like, like }, cursor, limit, id -> episode(p, id));
    }

    /**
     * Every figure of the report in one statement (binds: tenant twice, the facility scope twice, tenant three times), over the episodes whose latest state is approved or closed. Only verified services count; deaths are
     * counted per distinct subject (mother, newborn), never per event, before small-cell suppression. {@link #episode} says the same for one episode: keep in step, the comparison test checks both.
     */
    private static final String FIGURES = "with ep as materialized (select e.episode_id,e.mother_id,e.expected_delivery from mn_episode e"
        + " join (select distinct on (s.episode_id) s.episode_id,s.state from mn_episode_event s where s.tenant_id=? order by s.episode_id,s.seq desc) st on st.episode_id=e.episode_id and st.state in ('APPROVED','CLOSED')"
        + " where e.tenant_id=? and (?::uuid[] is null or e.facility_ref = any(?::uuid[]))),"
        + " ev as (select ep.episode_id,ep.mother_id,x.service_code,x.outcome,x.newborn_id,v.decision from ep join mn_service_event x on x.tenant_id=? and x.episode_id=ep.episode_id"
        + " left join mn_service_verification v on v.tenant_id=x.tenant_id and v.event_id=x.event_id),"
        + " per as (select episode_id,count(*) filter (where service_code='ANC_VISIT') as anc,bool_or(service_code='DELIVERY') as delivered,bool_or(service_code='POSTNATAL_MOTHER') as mother,"
        + "count(distinct newborn_id) filter (where service_code='POSTNATAL_NEWBORN') as newborns from ev where decision='VERIFIED' group by episode_id)"
        + " select (select count(*) from ep),(select count(*) from ep where expected_delivery is null),count(*) filter (where anc>=1),count(*) filter (where anc>=4),count(*) filter (where delivered),"
        + "(select count(*) from ev where decision='VERIFIED' and service_code='DELIVERY' and outcome='LIVE_BIRTH'),(select count(*) from ev where decision='VERIFIED' and service_code='DELIVERY' and outcome<>'LIVE_BIRTH'),"
        + "count(*) filter (where mother),coalesce(sum(newborns),0),(select count(distinct mother_id) from ev where decision='VERIFIED' and service_code='POSTNATAL_MOTHER' and outcome='MATERNAL_DEATH'),"
        + "(select count(distinct newborn_id) from ev where decision='VERIFIED' and service_code='POSTNATAL_NEWBORN' and outcome='NEONATAL_DEATH'),(select count(*) from ev where decision is null),"
        + "(select count(*) from ep join mn_newborn_link l on l.tenant_id=? and l.episode_id=ep.episode_id where not exists (select 1 from mn_newborn_link_review q where q.tenant_id=l.tenant_id and q.link_id=l.link_id)),"
        + "(select count(*) from ep join mn_referral f on f.tenant_id=? and f.episode_id=ep.episode_id) from per";

    @Transactional
    public Report report(Principal p) {
        UUID[] fac = facilityArray(gate.requireScoped(p, "MATERNAL_REPORT", REPORT));
        UUID t = p.scope().tenantId();
        long[] n = com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.queryForObject(FIGURES, (rs, i) -> { long[] r = new long[14]; for (int k = 0; k < r.length; k++) r[k] = rs.getLong(k + 1); return r; }, t, t, fac, fac, t, t, t));
        long approved = n[0], eddUnknown = n[1], anc1 = n[2], anc4 = n[3], deliveries = n[4], live = n[5], still = n[6], pncMother = n[7], pncNewborn = n[8], maternalDeaths = n[9], neonatalDeaths = n[10], unverifiedEvents = n[11],
            unverifiedLinks = n[12], referrals = n[13];
        Instant watermark = db.queryForObject("select greatest((select max(created_at) from mn_episode where tenant_id=? and (?::uuid[] is null or facility_ref = any(?::uuid[]))),"
            + "(select max(e.recorded_at) from mn_service_event e join mn_episode m on m.tenant_id=e.tenant_id and m.episode_id=e.episode_id where e.tenant_id=? and (?::uuid[] is null or m.facility_ref = any(?::uuid[]))))",
            (rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant(), p.scope().tenantId(), fac, fac, p.scope().tenantId(), fac, fac);
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        List<Cell> cells = List.of(cell("EPISODES_APPROVED", approved, threshold), cell("ANC_AT_LEAST_ONE", anc1, threshold), cell("ANC_AT_LEAST_FOUR", anc4, threshold), cell("DELIVERIES_VERIFIED", deliveries, threshold),
            cell("LIVE_BIRTHS", live, threshold), cell("STILLBIRTHS", still, threshold), cell("POSTNATAL_MOTHERS_SEEN", pncMother, threshold), cell("POSTNATAL_NEWBORNS_SEEN", pncNewborn, threshold),
            cell("MATERNAL_DEATHS", maternalDeaths, threshold), cell("NEONATAL_DEATHS", neonatalDeaths, threshold));
        audit.record(p, "MATERNAL_REPORT", "mn_report", PROGRAMME_REF, PURPOSE_NAME, "GENERATED");
        return new Report(PROGRAMME_REF, pack == null ? null : pack.versionLabel(), threshold, cells, unverifiedEvents, unverifiedLinks, referrals, eddUnknown, watermark);
    }

    /** Small cells (1 to threshold-1) are withheld; zero is a true zero and is shown. */
    static Cell cell(String name, long value) { return cell(name, value, SUPPRESSION_THRESHOLD); }

    static Cell cell(String name, long value, int threshold) {
        boolean small = value > 0 && value < threshold;
        return new Cell(name, small ? null : value, small);
    }

    private String state(Principal p, UUID episodeId) {
        var r = db.queryForList("select state from mn_episode_event where tenant_id=? and episode_id=? order by seq desc limit 1", String.class, p.scope().tenantId(), episodeId);
        return r.isEmpty() ? "PROPOSED" : r.getFirst();
    }

    private EpisodeView episode(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var head = db.query("select mother_id,pack_id,episode_ref,expected_delivery,expected_delivery_basis,proposed_by,facility_ref from mn_episode where tenant_id=? and episode_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class) }, t, id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        UUID mother = (UUID) h[0], packId = (UUID) h[1];
        var pack = packs.packFor(p, packId);
        String state = state(p, id);
        var decided = db.queryForList("select actor from mn_episode_event where tenant_id=? and episode_id=? and state in ('APPROVED','REJECTED') order by seq limit 1", String.class, t, id);
        List<LinkView> links = db.query("select l.link_id,l.newborn_id,n.given_name||' '||n.family_name,n.birth_date,l.evidence_ref,l.proposed_by,r.decision,r.actor from mn_newborn_link l"
            + " join mn_person n on n.tenant_id=l.tenant_id and n.person_id=l.newborn_id left join mn_newborn_link_review r on r.tenant_id=l.tenant_id and r.link_id=l.link_id"
            + " where l.tenant_id=? and l.episode_id=? order by l.created_at",
            (rs, i) -> new LinkView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8)), t, id);
        List<EventView> events = db.query("select e.event_id,e.service_code,e.visit_ref,e.newborn_id,e.outcome,e.event_time,e.actor,v.decision,v.actor from mn_service_event e"
            + " left join mn_service_verification v on v.tenant_id=e.tenant_id and v.event_id=e.event_id where e.tenant_id=? and e.episode_id=? order by e.seq",
            (rs, i) -> new EventView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8), rs.getString(9)), t, id);
        List<ReferralView> refs = db.query("select referral_id,reason_code,destination_ref,actor,occurred_at from mn_referral where tenant_id=? and episode_id=? order by seq",
            (rs, i) -> new ReferralView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), t, id);
        List<String> exceptions = new ArrayList<>();
        if (state.equals("PROPOSED")) exceptions.add("AWAITING_APPROVAL");
        if (h[3] == null) exceptions.add("EXPECTED_DELIVERY_UNKNOWN");
        if (events.stream().anyMatch(e -> e.verification() == null)) exceptions.add("EVENT_AWAITING_VERIFICATION");
        if (links.stream().anyMatch(l -> l.review() == null)) exceptions.add("NEWBORN_LINK_AWAITING_REVIEW");
        if (!refs.isEmpty()) exceptions.add("REFERRED");
        return new EpisodeView(id, (String) h[2], mother, personName(p, mother), pack.programmeRef(), packId, pack.versionLabel(), state, (LocalDate) h[3], (String) h[4], (String) h[5],
            decided.isEmpty() ? null : decided.getFirst(), links, events, refs, exceptions, (UUID) h[6]);
    }
}
