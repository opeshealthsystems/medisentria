package com.opeshealth.medisentria.patients;

import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher;
import com.opeshealth.healthcore.mpi.match.FellegiSunterMatcher.Person;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-05 patient identity and MPI, as a local adapter: the national MPI stays with OHN (binding reuse decision). Possible duplicates are scored by the
 * already-integrated HealthCore {@link FellegiSunterMatcher} (the same adapted matcher MS-11 calls); no new matcher is written here.
 * Invariants: no automatic merge, whatever the score (registration only records candidates); a merge or a split repair is proposed by one identity steward
 * against the link versions they saw and decided by a different steward with step-up, and approval fails if either version moved; approval records
 * downstream correction notices (recorded, not sent); a pseudonymous national link is attached only where a privacy officer has recorded a permit for every
 * source namespace in the link. Missing is never zero: rates and counts that cannot be computed are null.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PatientIdentityService {
    static final Set<String> PURPOSE = Set.of("patient_identity");
    static final Set<String> GENDERS = Set.of("female", "male", "other", "unknown");
    static final Set<String> STATUSES = Set.of("UNMATCHED", "LINKED", "REVIEW");
    static final String MATCHER_REF = "healthcore-mpi:FellegiSunterMatcher";
    static final String DEFINITION_VERSION = "mpi-duplicates-unmatched-v1";
    static final double CANDIDATE_FLOOR = 0.68;
    static final Pattern NAMESPACE = Pattern.compile("[a-z0-9][a-z0-9_.:-]{1,79}");
    static final Pattern PSEUDONYM = Pattern.compile("psn:[A-Za-z0-9_.-]{8,116}");
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("registration_officer", "identity_steward", "privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("registration_officer"), PURPOSE, false);
    public static final Gate.Requirement STEWARD = Gate.Requirement.of(Set.of("identity_steward"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("identity_steward"), PURPOSE, true);
    public static final Gate.Requirement PERMIT = Gate.Requirement.of(Set.of("privacy_officer"), PURPOSE, true);

    public record RegisterCommand(UUID recordId, String sourceNamespace, String sourcePatientRef, String identifierIssuer, String identifierValue,
        String familyName, String givenName, LocalDate birthDate, String gender, String phone) {}
    public record RecordView(UUID recordId, String sourceNamespace, String sourcePatientRef, String identifierIssuer, String identifierValue, String familyName,
        String givenName, LocalDate birthDate, String gender, UUID linkId, int linkVersion, String status, boolean nationalLinked, String registeredBy, Instant createdAt) {}
    public record CandidateView(UUID candidateId, UUID recordA, UUID recordB, double score, String classification, String matchEvidence, String matcherRef, String state, Instant createdAt) {}
    public record Registration(RecordView record, String outcome, List<CandidateView> candidates) {}
    public record ChangeView(UUID changeId, String kind, UUID candidateId, UUID targetLink, UUID otherLink, UUID recordId, int targetVersion, Integer otherVersion,
        String reasonCode, String evidenceRef, String proposedBy, String state, String decidedBy, String decisionReason, Instant createdAt) {}
    public record CorrectionView(UUID correctionId, UUID changeId, UUID recordId, UUID fromLink, UUID toLink, String state, Instant createdAt) {}
    public record Detail(RecordView record, List<RecordView> linkMembers, List<CandidateView> candidates, List<ChangeView> changes, List<CorrectionView> corrections, Instant asOf) {}
    public record PageOf(List<RecordView> items, String nextCursor, Instant asOf, long openCandidates) {}
    public record SearchResult(List<RecordView> items, Instant asOf) {}
    public record PermitView(UUID permitId, String sourceNamespace, String permitRef, String actor, Instant createdAt) {}
    public record NamespaceRow(String sourceNamespace, long records, long unmatched, boolean nationalPermit) {}
    public record Report(String definitionVersion, Instant asOf, long sourceRecords, long links, long linkedRecords, long unmatchedSources, long openCandidates, long openAutoMatch,
        long openProbable, long openIdentifierOnly, long dismissedCandidates, long mergesApproved, long unmergesApproved, long changesRejected, long pendingChanges,
        long correctionsRecorded, long nationalLinks, Double duplicateCandidatePercent, List<NamespaceRow> byNamespace) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public PatientIdentityService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    // Current link of a record: latest membership event.
    private static String cur(String alias) { return "(select m.link_id from mpi_membership m where m.tenant_id=" + alias + ".tenant_id and m.record_id=" + alias + ".record_id order by m.seq desc limit 1)"; }
    /** The records whose latest membership is the link of this record, found through the link and never by reading every record. */
    private static final String MEMBERS = "(select count(*) from mpi_membership m2 where m2.tenant_id=r.tenant_id and m2.link_id=" + cur("r") + " and not exists(select 1 from mpi_membership m3 where m3.tenant_id=m2.tenant_id and m3.record_id=m2.record_id and m3.seq>m2.seq))";
    private static final String VERSION_OF = "1+(select count(*) from mpi_change c join mpi_change_decision d on d.tenant_id=c.tenant_id and d.change_id=c.change_id and d.decision='APPROVED' where c.tenant_id=? and (c.target_link=? or c.other_link=?))";
    private static final String OPEN_CANDIDATE = "not exists(select 1 from mpi_candidate_review v where v.tenant_id=k.tenant_id and v.candidate_id=k.candidate_id)"
        + " and not exists(select 1 from mpi_change c join mpi_change_decision d on d.tenant_id=c.tenant_id and d.change_id=c.change_id and d.decision='APPROVED' where c.tenant_id=k.tenant_id and c.candidate_id=k.candidate_id)"
        + " and (select m.link_id from mpi_membership m where m.tenant_id=k.tenant_id and m.record_id=k.record_a order by m.seq desc limit 1)"
        + " <> (select m.link_id from mpi_membership m where m.tenant_id=k.tenant_id and m.record_id=k.record_b order by m.seq desc limit 1)";
    private static final String HAS_OPEN = "exists(select 1 from mpi_candidate k where k.tenant_id=r.tenant_id and (k.record_a=r.record_id or k.record_b=r.record_id) and " + OPEN_CANDIDATE + ")";
    private static final String STATUS = "case when " + HAS_OPEN + " then 'REVIEW' when " + MEMBERS + ">1 then 'LINKED' else 'UNMATCHED' end";
    private static final String RECORD_COLUMNS = "select r.record_id,r.source_namespace,r.source_patient_ref,r.identifier_issuer,r.identifier_value,r.family_name,r.given_name,r.birth_date,r.gender,"
        + cur("r") + " as link," + STATUS + " as st,exists(select 1 from mpi_national_link n where n.tenant_id=r.tenant_id and n.link_id=" + cur("r") + ") as nat,r.registered_by,r.created_at from mpi_record r ";

    private RecordView mapRecord(java.sql.ResultSet rs, UUID t) throws java.sql.SQLException {
        UUID link = rs.getObject("link", UUID.class);
        return new RecordView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getObject(8, LocalDate.class),
            rs.getString(9), link, version(t, link), rs.getString("st"), rs.getBoolean("nat"), rs.getString("registered_by"), rs.getTimestamp("created_at").toInstant());
    }
    private int version(UUID t, UUID link) { Integer v = db.queryForObject("select " + VERSION_OF, Integer.class, t, link, link); return v == null ? 1 : v; }
    private Optional<RecordView> findRecord(UUID t, UUID recordId) { return db.query(RECORD_COLUMNS + "where r.tenant_id=? and r.record_id=?", (rs, n) -> mapRecord(rs, t), t, recordId).stream().findFirst(); }
    private RecordView record(UUID t, UUID recordId) { return findRecord(t, recordId).orElseThrow(FoundationExceptions.Missing::new); }
    private List<RecordView> members(UUID t, UUID link) {
        return db.query(RECORD_COLUMNS + "where r.tenant_id=? and " + cur("r") + "=? order by r.created_at,r.record_id", (rs, n) -> mapRecord(rs, t), t, link);
    }

    private static final String CANDIDATE_STATE = "case when exists(select 1 from mpi_candidate_review v where v.tenant_id=k.tenant_id and v.candidate_id=k.candidate_id) then 'DISMISSED'"
        + " when exists(select 1 from mpi_change c join mpi_change_decision d on d.tenant_id=c.tenant_id and d.change_id=c.change_id and d.decision='APPROVED' where c.tenant_id=k.tenant_id and c.candidate_id=k.candidate_id) then 'MERGED'"
        + " when " + OPEN_CANDIDATE + " then 'OPEN' else 'RESOLVED' end";
    private static final String CANDIDATE_COLUMNS = "select k.candidate_id,k.record_a,k.record_b,k.score,k.classification,k.match_evidence,k.matcher_ref," + CANDIDATE_STATE + " as st,k.created_at from mpi_candidate k ";
    private static CandidateView mapCandidate(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new CandidateView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getDouble(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString("st"), rs.getTimestamp("created_at").toInstant());
    }
    private CandidateView candidate(UUID t, UUID candidateId) {
        var r = db.query(CANDIDATE_COLUMNS + "where k.tenant_id=? and k.candidate_id=?", PatientIdentityService::mapCandidate, t, candidateId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    private static final String CHANGE_COLUMNS = "select c.change_id,c.kind,c.candidate_id,c.target_link,c.other_link,c.record_id,c.target_version,c.other_version,c.reason_code,c.evidence_ref,c.proposed_by,"
        + "coalesce(d.decision,'PROPOSED') as st,d.actor as da,d.reason_code as dr,c.created_at from mpi_change c left join mpi_change_decision d on d.tenant_id=c.tenant_id and d.change_id=c.change_id ";
    private static ChangeView mapChange(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new ChangeView(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
            rs.getInt(7), (Integer) rs.getObject(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString("st"), rs.getString("da"), rs.getString("dr"), rs.getTimestamp("created_at").toInstant());
    }
    private ChangeView change(UUID t, UUID changeId) {
        var r = db.query(CHANGE_COLUMNS + "where c.tenant_id=? and c.change_id=?", PatientIdentityService::mapChange, t, changeId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }
    private boolean pendingOn(UUID t, UUID link) {
        return !db.queryForList("select 1 from mpi_change c where c.tenant_id=? and (c.target_link=? or c.other_link=?) and not exists(select 1 from mpi_change_decision d where d.tenant_id=c.tenant_id and d.change_id=c.change_id)",
            Integer.class, t, link, link).isEmpty();
    }

    private static void validate(RegisterCommand c) {
        Check.required(c, "command"); Check.required(c.recordId(), "recordId"); Check.match(c.sourceNamespace(), NAMESPACE, "sourceNamespace");
        Check.match(c.sourcePatientRef(), Check.OPAQUE, "sourcePatientRef"); Check.match(c.identifierIssuer(), Check.CODE, "identifierIssuer"); Check.match(c.identifierValue(), Check.OPAQUE, "identifierValue");
        Check.text(c.familyName(), 120, "familyName"); Check.text(c.givenName(), 120, "givenName"); Check.required(c.birthDate(), "birthDate"); Check.in(c.gender(), GENDERS, "gender");
        if (c.phone() != null && !c.phone().isBlank() && !c.phone().matches("[0-9+ ]{6,20}")) throw new IllegalArgumentException("Invalid phone");
        if (c.birthDate().isAfter(LocalDate.now()) || c.birthDate().isBefore(LocalDate.of(1900, 1, 1))) throw new IllegalArgumentException("Invalid birthDate");
    }
    static String fingerprint(RegisterCommand c) {
        String s = String.join("|", c.sourceNamespace(), c.sourcePatientRef(), c.identifierIssuer(), c.identifierValue(), c.familyName().trim(), c.givenName().trim(), c.birthDate().toString(), c.gender(),
            c.phone() == null ? "" : c.phone().trim());
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    /** Field-by-field agreement, stored as the candidate's match evidence. It explains the matcher score; it is not a second score. */
    static String evidence(RegisterCommand c, Person o, boolean sameIdentifier) {
        String fam = c.familyName().trim().equalsIgnoreCase(o.familyName()) ? "EXACT" : FellegiSunterMatcher.phoneticKey(c.familyName()).equals(FellegiSunterMatcher.phoneticKey(o.familyName())) ? "PHONETIC" : "DIFFERENT";
        String giv = c.givenName().trim().equalsIgnoreCase(o.givenName()) ? "EXACT" : FellegiSunterMatcher.phoneticKey(c.givenName()).equals(FellegiSunterMatcher.phoneticKey(o.givenName())) ? "PHONETIC" : "DIFFERENT";
        String dob = c.birthDate().equals(o.birthDate()) ? "EXACT" : o.birthDate() != null && c.birthDate().getYear() == o.birthDate().getYear() ? "SAME_YEAR" : "DIFFERENT";
        String gen = c.gender().equalsIgnoreCase(o.gender()) ? "SAME" : "DIFFERENT";
        String ph = c.phone() == null || c.phone().isBlank() || o.phone() == null ? "MISSING" : c.phone().trim().equals(o.phone()) ? "SAME" : "DIFFERENT";
        return "family=" + fam + ";given=" + giv + ";birthDate=" + dob + ";gender=" + gen + ";phone=" + ph + ";identifier=" + (sameIdentifier ? "SAME" : "DIFFERENT");
    }

    /**
     * Registers one source patient record and records possible duplicates for human review. Never merges, whatever the score. Replaying the same record id with
     * the same content returns the stored registration; the same id with different content is a conflict; a source reference is registered once per namespace.
     */
    @Transactional
    public Registration register(Principal p, RegisterCommand c) {
        gate.require(p, "MPI_RECORD_REGISTER", REGISTER);
        validate(c);
        UUID t = p.scope().tenantId();
        String fp = fingerprint(c);
        var prior = db.queryForList("select fingerprint from mpi_record where tenant_id=? and record_id=?", String.class, t, c.recordId());
        if (!prior.isEmpty()) {
            if (!prior.getFirst().equals(fp)) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
            var cands = db.query(CANDIDATE_COLUMNS + "where k.tenant_id=? and k.record_b=? order by k.score desc,k.candidate_id", PatientIdentityService::mapCandidate, t, c.recordId());
            return new Registration(record(t, c.recordId()), cands.isEmpty() ? "NEW_SOURCE_RECORD" : "POSSIBLE_DUPLICATE", cands);
        }
        if (!db.queryForList("select 1 from mpi_record where tenant_id=? and source_namespace=? and source_patient_ref=?", Integer.class, t, c.sourceNamespace(), c.sourcePatientRef()).isEmpty())
            throw new FoundationExceptions.Conflict("SOURCE_ALREADY_REGISTERED");
        String key = FellegiSunterMatcher.phoneticKey(c.familyName());
        // Blocking: same phonetic family key, same birth date or same issuer identifier. The matcher scores every blocked pair.
        var rows = db.query("select record_id,family_name,given_name,birth_date,gender,phone,(identifier_issuer=? and identifier_value=?) from mpi_record where tenant_id=? and (family_key=? or birth_date=? or (identifier_issuer=? and identifier_value=?)) limit 500",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), new Person(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6)), rs.getBoolean(7) },
            c.identifierIssuer(), c.identifierValue(), t, key, c.birthDate(), c.identifierIssuer(), c.identifierValue());
        db.update("insert into mpi_record(tenant_id,record_id,source_namespace,source_patient_ref,identifier_issuer,identifier_value,family_name,given_name,birth_date,gender,phone,family_key,fingerprint,registered_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.recordId(), c.sourceNamespace(), c.sourcePatientRef(), c.identifierIssuer(), c.identifierValue(), c.familyName().trim(), c.givenName().trim(), c.birthDate(), c.gender(),
            c.phone() == null || c.phone().isBlank() ? null : c.phone().trim(), key, fp, p.actor());
        db.update("insert into mpi_membership(tenant_id,record_id,link_id,actor) values (?,?,?,?)", t, c.recordId(), c.recordId(), p.actor());
        int found = 0;
        for (Object[] r : rows) {
            Person o = (Person) r[1]; boolean sameId = (Boolean) r[2];
            double s = FellegiSunterMatcher.score(c.familyName().trim(), c.givenName().trim(), c.birthDate(), c.gender(), c.phone(), o);
            String cls = s >= CANDIDATE_FLOOR ? FellegiSunterMatcher.classify(s) : sameId ? "IDENTIFIER_ONLY" : null;
            if (cls == null) continue;
            db.update("insert into mpi_candidate(tenant_id,candidate_id,record_a,record_b,score,classification,match_evidence,matcher_ref) values (?,?,?,?,?,?,?,?)",
                t, UUID.randomUUID(), r[0], c.recordId(), s, cls, evidence(c, o, sameId), MATCHER_REF);
            found++;
        }
        String outcome = found == 0 ? "NEW_SOURCE_RECORD" : "POSSIBLE_DUPLICATE";
        audit.record(p, "MPI_RECORD_REGISTER", "mpi_record", c.recordId().toString(), "patient_identity", outcome);
        var cands = db.query(CANDIDATE_COLUMNS + "where k.tenant_id=? and k.record_b=? order by k.score desc,k.candidate_id", PatientIdentityService::mapCandidate, t, c.recordId());
        return new Registration(record(t, c.recordId()), outcome, cands);
    }

    /** Exact issuer identifier search. The value travels in a request body, never in a URL. No fuzzy matching here. */
    @Transactional
    public SearchResult search(Principal p, String issuer, String value) {
        gate.require(p, "MPI_SEARCH", READ);
        Check.match(issuer, Check.CODE, "identifierIssuer"); Check.match(value, Check.OPAQUE, "identifierValue");
        UUID t = p.scope().tenantId();
        var rows = db.query(RECORD_COLUMNS + "where r.tenant_id=? and r.identifier_issuer=? and r.identifier_value=? order by r.created_at,r.record_id limit 50", (rs, n) -> mapRecord(rs, t), t, issuer, value);
        audit.record(p, "MPI_SEARCH", "mpi_record", issuer, "patient_identity", rows.isEmpty() ? "NO_MATCH" : "FOUND");
        return new SearchResult(rows, Instant.now());
    }

    /** How a written person reference stands in this register. aliases are every form in which the same person may be written; never show them or the link to a caller without identity access. */
    public record Resolution(String status, Set<String> aliases) {}

    /**
     * For in-process use by surveillance: is this reference a registered person? A reference may be a record or person id (bare, "patient:" or "mpi:") or a source reference (bare or "namespace:reference").
     * REGISTERED, NOT_REGISTERED, or AMBIGUOUS when it fits people that are not linked to each other. Exact forms only: nothing is guessed. The caller enforces its own authorisation.
     */
    @Transactional(readOnly = true)
    public Resolution resolve(Principal p, String reference) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId();
        String bare = reference.startsWith("patient:") ? reference.substring(8) : reference.startsWith("mpi:") ? reference.substring(4) : reference;
        UUID id = null;
        try { id = UUID.fromString(bare); } catch (IllegalArgumentException notAnId) { /* a source reference */ }
        List<UUID> links = db.queryForList("select distinct " + cur("r") + " from mpi_record r where r.tenant_id=? and (r.record_id=?::uuid or " + cur("r") + "=?::uuid or r.source_patient_ref=? or r.source_namespace||':'||r.source_patient_ref=?)", UUID.class, t, id, id, reference, reference);
        if (links.isEmpty()) return new Resolution("NOT_REGISTERED", Set.of(reference));
        if (links.size() > 1) return new Resolution("AMBIGUOUS", Set.of(reference));
        Set<String> all = new HashSet<>(Set.of(reference));
        for (String prefix : List.of("", "patient:", "mpi:")) all.add(prefix + links.getFirst());
        db.query("select r.record_id,r.source_namespace,r.source_patient_ref from mpi_record r where r.tenant_id=? and " + cur("r") + "=?", rs -> {
            for (String prefix : List.of("", "patient:", "mpi:")) all.add(prefix + rs.getString(1));
            all.add(rs.getString(3)); all.add(rs.getString(2) + ":" + rs.getString(3));
        }, t, links.getFirst());
        return new Resolution("REGISTERED", all);
    }

    /**
     * Birth date and sex for person references, as a from-item for aggregate reports (binds: those of {@code references}, a select of one text column, then the tenant). Same forms as {@link #resolve};
     * a reference that fits no person is left out, one that fits several has no values, and a value on which the linked source records disagree is null. Row-level results must never leave the caller's own statement.
     */
    public static String demographics(String references) {
        return "(with refs(reference) as (select distinct * from (" + references + ") q), m as materialized (select r.record_id," + cur("r") + " as link_id,r.source_namespace,r.source_patient_ref,r.birth_date,r.gender from mpi_record r where r.tenant_id=?),"
            + " forms(form,link_id) as (select source_patient_ref::text,link_id from m union all select source_namespace||':'||source_patient_ref,link_id from m),"
            + " ids(form,link_id) as (select record_id::text,link_id from m union all select link_id::text,link_id from m),"
            + " hits as (select f.reference,x.link_id from refs f join forms x on x.form=f.reference union select f.reference,x.link_id from refs f join ids x on x.form=lower(regexp_replace(f.reference,'^(patient:|mpi:)',''))),"
            + " people as (select m.link_id,case when count(distinct m.birth_date)=1 then min(m.birth_date) end as birth_date,case when count(distinct m.gender)=1 then nullif(min(m.gender),'unknown') end as sex from m group by m.link_id)"
            // Counted here and not filtered earlier: a "having count(*)=1" step is estimated at one row and turns the join into a scan of everyone for everyone.
            + " select h.reference,case when count(*)=1 then min(p.birth_date) end as birth_date,case when count(*)=1 then min(p.sex) end as sex from hits h join people p on p.link_id=h.link_id group by h.reference)";
    }

    /** Server-paginated workspace list, newest first, optionally filtered by derived status and registration period. The cursor is opaque to callers. */
    @Transactional(readOnly = true)
    public PageOf list(Principal p, String status, LocalDate periodStart, LocalDate periodEnd, String cursor, Integer limit) {
        gate.require(p, "MPI_RECORD_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATUSES, "status");
        if (periodStart != null && periodEnd != null && periodEnd.isBefore(periodStart)) throw new IllegalArgumentException("Invalid period");
        int size = limit == null ? 25 : Math.max(1, Math.min(100, limit));
        UUID t = p.scope().tenantId();
        StringBuilder where = new StringBuilder("where r.tenant_id=?"); List<Object> args = new ArrayList<>(List.of(t));
        if (status != null && !status.isBlank()) { where.append(" and ").append(STATUS).append("=?"); args.add(status); }
        if (periodStart != null) { where.append(" and r.created_at>=?"); args.add(java.sql.Timestamp.valueOf(periodStart.atStartOfDay())); }
        if (periodEnd != null) { where.append(" and r.created_at<?"); args.add(java.sql.Timestamp.valueOf(periodEnd.plusDays(1).atStartOfDay())); }
        if (cursor != null && !cursor.isBlank()) {
            String[] parts = cursor.split("_", 2);
            if (parts.length != 2) throw new IllegalArgumentException("Invalid cursor");
            try { args.add(java.sql.Timestamp.from(Instant.ofEpochSecond(0, 0).plusNanos(Long.parseLong(parts[0]) * 1000))); args.add(UUID.fromString(parts[1])); }
            catch (RuntimeException e) { throw new IllegalArgumentException("Invalid cursor"); }
            where.append(" and (r.created_at,r.record_id)<(?,?)");
        }
        args.add(size + 1);
        var rows = db.query(RECORD_COLUMNS + where + " order by r.created_at desc,r.record_id desc limit ?", (rs, n) -> mapRecord(rs, t), args.toArray());
        String next = null;
        if (rows.size() > size) {
            rows = rows.subList(0, size);
            RecordView last = rows.getLast();
            long micros = last.createdAt().getEpochSecond() * 1_000_000L + last.createdAt().getNano() / 1000;
            next = micros + "_" + last.recordId();
        }
        Long open = db.queryForObject("select count(*) from mpi_candidate k where k.tenant_id=? and " + OPEN_CANDIDATE, Long.class, t);
        return new PageOf(List.copyOf(rows), next, Instant.now(), open == null ? 0 : open);
    }

    @Transactional
    public Detail detail(Principal p, UUID recordId) {
        gate.require(p, "MPI_RECORD_READ", READ);
        UUID t = p.scope().tenantId();
        RecordView r = record(t, recordId);
        var cands = db.query(CANDIDATE_COLUMNS + "where k.tenant_id=? and (k.record_a=? or k.record_b=?) order by k.score desc,k.candidate_id", PatientIdentityService::mapCandidate, t, recordId, recordId);
        var changes = db.query(CHANGE_COLUMNS + "where c.tenant_id=? and (c.target_link=? or c.other_link=? or c.record_id=?) order by c.created_at,c.change_id", PatientIdentityService::mapChange, t, r.linkId(), r.linkId(), recordId);
        var corr = db.query("select correction_id,change_id,record_id,from_link,to_link,state,created_at from mpi_correction where tenant_id=? and (record_id=? or from_link=? or to_link=?) order by created_at,correction_id",
            (rs, n) -> new CorrectionView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6), rs.getTimestamp(7).toInstant()),
            t, recordId, r.linkId(), r.linkId());
        audit.record(p, "MPI_RECORD_READ", "mpi_record", recordId.toString(), "patient_identity", "READ");
        return new Detail(r, members(t, r.linkId()), cands, changes, corr, Instant.now());
    }

    /** A steward records that a candidate pair is not the same person. A dismissed candidate can no longer be proposed for merge. */
    @Transactional
    public CandidateView dismiss(Principal p, UUID candidateId, String reasonCode) {
        gate.require(p, "MPI_CANDIDATE_DISMISS", STEWARD);
        Check.required(candidateId, "candidateId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        CandidateView k = candidate(t, candidateId);
        if (k.state().equals("DISMISSED")) return k;
        if (!k.state().equals("OPEN")) throw gate.reject(p, "MPI_CANDIDATE_DISMISS", "mpi_candidate", candidateId.toString(), "patient_identity", "CANDIDATE_NOT_OPEN");
        db.update("insert into mpi_candidate_review(tenant_id,candidate_id,decision,reason_code,actor) values (?,?,'NOT_DUPLICATE',?,?)", t, candidateId, reasonCode, p.actor());
        audit.record(p, "MPI_CANDIDATE_DISMISS", "mpi_candidate", candidateId.toString(), "patient_identity", "NOT_DUPLICATE");
        return candidate(t, candidateId);
    }

    /** Proposes merging the two links of an open candidate. The proposal carries the link versions the steward saw; nothing changes until a different steward approves. */
    @Transactional
    public ChangeView proposeMerge(Principal p, UUID changeId, UUID candidateId, UUID survivorRecordId, int targetVersion, int otherVersion, String reasonCode, String evidenceRef) {
        gate.require(p, "MPI_MERGE_PROPOSE", STEWARD);
        Check.required(changeId, "changeId"); Check.required(candidateId, "candidateId"); Check.required(survivorRecordId, "survivorRecordId");
        Check.match(reasonCode, Check.CODE, "reasonCode"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        UUID t = p.scope().tenantId();
        var prior = db.query(CHANGE_COLUMNS + "where c.tenant_id=? and c.change_id=?", PatientIdentityService::mapChange, t, changeId);
        CandidateView k = candidate(t, candidateId);
        if (!survivorRecordId.equals(k.recordA()) && !survivorRecordId.equals(k.recordB())) throw new IllegalArgumentException("Invalid survivorRecordId");
        UUID otherRecord = survivorRecordId.equals(k.recordA()) ? k.recordB() : k.recordA();
        RecordView survivor = record(t, survivorRecordId), other = record(t, otherRecord);
        if (!prior.isEmpty()) {
            ChangeView c = prior.getFirst();
            if (c.kind().equals("MERGE") && candidateId.equals(c.candidateId()) && c.targetVersion() == targetVersion && Objects.equals(c.otherVersion(), otherVersion)
                && c.reasonCode().equals(reasonCode) && c.evidenceRef().equals(evidenceRef)) return c;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!k.state().equals("OPEN")) throw gate.reject(p, "MPI_MERGE_PROPOSE", "mpi_candidate", candidateId.toString(), "patient_identity", "CANDIDATE_NOT_OPEN");
        if (survivor.linkVersion() != targetVersion || other.linkVersion() != otherVersion) throw new FoundationExceptions.Conflict("LINK_VERSION_CHANGED");
        if (pendingOn(t, survivor.linkId()) || pendingOn(t, other.linkId())) throw new FoundationExceptions.Conflict("CHANGE_PENDING");
        db.update("insert into mpi_change(tenant_id,change_id,kind,candidate_id,target_link,other_link,target_version,other_version,reason_code,evidence_ref,proposed_by) values (?,?,'MERGE',?,?,?,?,?,?,?,?)",
            t, changeId, candidateId, survivor.linkId(), other.linkId(), targetVersion, otherVersion, reasonCode, evidenceRef, p.actor());
        audit.record(p, "MPI_MERGE_PROPOSE", "mpi_change", changeId.toString(), "patient_identity", "PROPOSED");
        return change(t, changeId);
    }

    /** Proposes a split repair: one record leaves its link and gets a new link of its own. Only a record in a link of two or more can be split out. */
    @Transactional
    public ChangeView proposeUnmerge(Principal p, UUID changeId, UUID recordId, int linkVersion, String reasonCode, String evidenceRef) {
        gate.require(p, "MPI_UNMERGE_PROPOSE", STEWARD);
        Check.required(changeId, "changeId"); Check.required(recordId, "recordId"); Check.match(reasonCode, Check.CODE, "reasonCode"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        UUID t = p.scope().tenantId();
        var prior = db.query(CHANGE_COLUMNS + "where c.tenant_id=? and c.change_id=?", PatientIdentityService::mapChange, t, changeId);
        RecordView r = record(t, recordId);
        if (!prior.isEmpty()) {
            ChangeView c = prior.getFirst();
            if (c.kind().equals("UNMERGE") && recordId.equals(c.recordId()) && c.targetVersion() == linkVersion && c.reasonCode().equals(reasonCode) && c.evidenceRef().equals(evidenceRef)) return c;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (r.linkVersion() != linkVersion) throw new FoundationExceptions.Conflict("LINK_VERSION_CHANGED");
        if (members(t, r.linkId()).size() < 2) throw gate.reject(p, "MPI_UNMERGE_PROPOSE", "mpi_record", recordId.toString(), "patient_identity", "NOTHING_TO_SPLIT");
        if (pendingOn(t, r.linkId())) throw new FoundationExceptions.Conflict("CHANGE_PENDING");
        db.update("insert into mpi_change(tenant_id,change_id,kind,target_link,other_link,record_id,target_version,reason_code,evidence_ref,proposed_by) values (?,?,'UNMERGE',?,?,?,?,?,?,?)",
            t, changeId, r.linkId(), UUID.randomUUID(), recordId, linkVersion, reasonCode, evidenceRef, p.actor());
        audit.record(p, "MPI_UNMERGE_PROPOSE", "mpi_change", changeId.toString(), "patient_identity", "PROPOSED");
        return change(t, changeId);
    }

    /**
     * A different steward, with step-up, approves or rejects a proposed merge or split. Approval re-checks that the link versions are unchanged and the candidate is
     * still open, moves the records and records one downstream correction notice per moved record. Repeating the same decision returns the stored change.
     */
    @Transactional
    public ChangeView decide(Principal p, UUID changeId, String decision, String reasonCode) {
        gate.require(p, "MPI_CHANGE_DECIDE", DECIDE);
        Check.required(changeId, "changeId"); Check.in(decision, Set.of("APPROVED", "REJECTED"), "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        ChangeView c = change(t, changeId);
        if (!c.state().equals("PROPOSED")) { if (c.state().equals(decision) && p.actor().equals(c.decidedBy())) return c; throw new FoundationExceptions.Conflict("ALREADY_DECIDED"); }
        if (p.actor().equals(c.proposedBy())) throw gate.reject(p, "MPI_CHANGE_DECIDE", "mpi_change", changeId.toString(), "patient_identity", "SELF_APPROVAL");
        if (decision.equals("APPROVED")) {
            if (version(t, c.targetLink()) != c.targetVersion() || (c.otherVersion() != null && version(t, c.otherLink()) != c.otherVersion())) throw new FoundationExceptions.Conflict("LINK_VERSION_CHANGED");
            List<UUID[]> moves = new ArrayList<>(); // record, from, to
            if (c.kind().equals("MERGE")) {
                if (!candidate(t, c.candidateId()).state().equals("OPEN")) throw gate.reject(p, "MPI_CHANGE_DECIDE", "mpi_change", changeId.toString(), "patient_identity", "CANDIDATE_NOT_OPEN");
                var a = db.queryForList("select national_pseudonym from mpi_national_link where tenant_id=? and link_id=?", String.class, t, c.targetLink());
                var b = db.queryForList("select national_pseudonym from mpi_national_link where tenant_id=? and link_id=?", String.class, t, c.otherLink());
                if (!a.isEmpty() && !b.isEmpty() && !a.getFirst().equals(b.getFirst())) throw gate.reject(p, "MPI_CHANGE_DECIDE", "mpi_change", changeId.toString(), "patient_identity", "NATIONAL_LINK_CONFLICT");
                for (RecordView m : members(t, c.otherLink())) moves.add(new UUID[] { m.recordId(), c.otherLink(), c.targetLink() });
            } else {
                RecordView r = record(t, c.recordId());
                if (!r.linkId().equals(c.targetLink()) || members(t, c.targetLink()).size() < 2) throw gate.reject(p, "MPI_CHANGE_DECIDE", "mpi_change", changeId.toString(), "patient_identity", "NOTHING_TO_SPLIT");
                moves.add(new UUID[] { c.recordId(), c.targetLink(), c.otherLink() });
            }
            db.update("insert into mpi_change_decision(tenant_id,change_id,decision,reason_code,actor) values (?,?,'APPROVED',?,?)", t, changeId, reasonCode, p.actor());
            for (UUID[] m : moves) {
                db.update("insert into mpi_membership(tenant_id,record_id,link_id,change_id,actor) values (?,?,?,?,?)", t, m[0], m[2], changeId, p.actor());
                db.update("insert into mpi_correction(tenant_id,correction_id,change_id,record_id,from_link,to_link,state) values (?,?,?,?,?,?,'RECORDED_NOT_SENT')", t, UUID.randomUUID(), changeId, m[0], m[1], m[2]);
            }
            audit.record(p, "MPI_CHANGE_DECIDE", "mpi_change", changeId.toString(), "patient_identity", c.kind().equals("MERGE") ? "MERGED" : "SPLIT");
        } else {
            db.update("insert into mpi_change_decision(tenant_id,change_id,decision,reason_code,actor) values (?,?,'REJECTED',?,?)", t, changeId, reasonCode, p.actor());
            audit.record(p, "MPI_CHANGE_DECIDE", "mpi_change", changeId.toString(), "patient_identity", "REJECTED");
        }
        return change(t, changeId);
    }

    /** The privacy officer records, with step-up, that a source namespace may take part in pseudonymous national linkage. */
    @Transactional
    public PermitView permit(Principal p, UUID permitId, String sourceNamespace, String permitRef) {
        gate.require(p, "MPI_NATIONAL_PERMIT", PERMIT);
        Check.required(permitId, "permitId"); Check.match(sourceNamespace, NAMESPACE, "sourceNamespace"); Check.match(permitRef, Check.REF, "permitRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select permit_id,source_namespace,permit_ref,actor,created_at from mpi_national_permit where tenant_id=? and (permit_id=? or source_namespace=?)",
            (rs, n) -> new PermitView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), t, permitId, sourceNamespace);
        if (!prior.isEmpty()) {
            PermitView v = prior.getFirst();
            if (v.permitId().equals(permitId) && v.sourceNamespace().equals(sourceNamespace) && v.permitRef().equals(permitRef)) return v;
            throw new FoundationExceptions.Conflict(v.permitId().equals(permitId) ? "REQUEST_ID_REUSED" : "PERMIT_EXISTS");
        }
        db.update("insert into mpi_national_permit(tenant_id,permit_id,source_namespace,permit_ref,actor) values (?,?,?,?,?)", t, permitId, sourceNamespace, permitRef, p.actor());
        audit.record(p, "MPI_NATIONAL_PERMIT", "mpi_national_permit", permitId.toString(), "patient_identity", "PERMITTED");
        return new PermitView(permitId, sourceNamespace, permitRef, p.actor(), Instant.now());
    }

    @Transactional(readOnly = true)
    public List<PermitView> permits(Principal p) {
        gate.require(p, "MPI_NATIONAL_PERMIT_LIST", READ);
        return db.query("select permit_id,source_namespace,permit_ref,actor,created_at from mpi_national_permit where tenant_id=? order by source_namespace",
            (rs, n) -> new PermitView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), p.scope().tenantId());
    }

    /** Attaches a pseudonymous national link (never a real identifier) to a record's current link, only where every source namespace in the link is permitted. */
    @Transactional
    public RecordView nationalLink(Principal p, UUID recordId, String nationalPseudonym) {
        gate.require(p, "MPI_NATIONAL_LINK", DECIDE);
        Check.required(recordId, "recordId"); Check.match(nationalPseudonym, PSEUDONYM, "nationalPseudonym");
        UUID t = p.scope().tenantId();
        RecordView r = record(t, recordId);
        var existing = db.queryForList("select national_pseudonym from mpi_national_link where tenant_id=? and link_id=?", String.class, t, r.linkId());
        if (!existing.isEmpty()) { if (existing.getFirst().equals(nationalPseudonym)) return r; throw new FoundationExceptions.Conflict("NATIONAL_LINK_EXISTS"); }
        for (RecordView m : members(t, r.linkId()))
            if (db.queryForList("select 1 from mpi_national_permit where tenant_id=? and source_namespace=?", Integer.class, t, m.sourceNamespace()).isEmpty())
                throw gate.reject(p, "MPI_NATIONAL_LINK", "mpi_record", recordId.toString(), "patient_identity", "NATIONAL_LINK_NOT_PERMITTED");
        if (!db.queryForList("select 1 from mpi_national_link where tenant_id=? and national_pseudonym=?", Integer.class, t, nationalPseudonym).isEmpty()) throw new FoundationExceptions.Conflict("PSEUDONYM_IN_USE");
        db.update("insert into mpi_national_link(tenant_id,link_id,national_pseudonym,actor) values (?,?,?,?)", t, r.linkId(), nationalPseudonym, p.actor());
        audit.record(p, "MPI_NATIONAL_LINK", "mpi_record", recordId.toString(), "patient_identity", "LINKED");
        return record(t, recordId);
    }

    /** Duplicate candidates and unmatched sources. Aggregate only: no names or identifiers. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "MPI_REPORT", READ);
        return com.opeshealth.medisentria.foundation.KeptFigures.read(p, "patients", () -> count(p));
    }
    private Report count(Principal p) {
        UUID t = p.scope().tenantId();
        long[] r = db.queryForObject("select count(*),count(distinct link),count(*) filter (where st='LINKED'),count(*) filter (where st='UNMATCHED') from (select " + cur("r") + " as link," + STATUS + " as st from mpi_record r where r.tenant_id=?) x",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4) }, t);
        long[] k = db.queryForObject("select count(*) filter (where st='OPEN'),count(*) filter (where st='OPEN' and cls='AUTO_MATCH'),count(*) filter (where st='OPEN' and cls='PROBABLE_REVIEW'),count(*) filter (where st='OPEN' and cls='IDENTIFIER_ONLY'),count(*) filter (where st='DISMISSED'),count(*)"
            + " from (select k.classification as cls," + CANDIDATE_STATE + " as st from mpi_candidate k where k.tenant_id=?) x",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6) }, t);
        long[] c = db.queryForObject("select count(*) filter (where c.kind='MERGE' and d.decision='APPROVED'),count(*) filter (where c.kind='UNMERGE' and d.decision='APPROVED'),count(*) filter (where d.decision='REJECTED'),count(*) filter (where d.decision is null)"
            + " from mpi_change c left join mpi_change_decision d on d.tenant_id=c.tenant_id and d.change_id=c.change_id where c.tenant_id=?", (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4) }, t);
        Long corr = db.queryForObject("select count(*) from mpi_correction where tenant_id=?", Long.class, t);
        Long nat = db.queryForObject("select count(*) from mpi_national_link where tenant_id=?", Long.class, t);
        var ns = db.query("select ns,count(*),count(*) filter (where st='UNMATCHED'),bool_or(pm) from (select r.source_namespace as ns," + STATUS + " as st,"
            + "exists(select 1 from mpi_national_permit q where q.tenant_id=r.tenant_id and q.source_namespace=r.source_namespace) as pm from mpi_record r where r.tenant_id=?) x group by ns order by ns",
            (rs, n) -> new NamespaceRow(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getBoolean(4)), t);
        Double pct = r[0] == 0 ? null : Math.round(k[5] * 1000.0 / r[0]) / 10.0;
        return new Report(DEFINITION_VERSION, Instant.now(), r[0], r[1], r[2], r[3], k[0], k[1], k[2], k[3], k[4], c[0], c[1], c[2], c[3], corr == null ? 0 : corr, nat == null ? 0 : nat, pct, ns);
    }
}
