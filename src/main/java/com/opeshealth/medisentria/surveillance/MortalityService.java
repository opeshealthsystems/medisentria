package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-24 mortality and morbidity surveillance. A death record is a sensitive identifiable record: every operation needs an approved grant for the purpose `mortality_surveillance`, the cause of
 * death (certificate text and codes) is shown only to the roles that need it, and each open of a record and each list is written to the audit trail.
 * Invariants: (1) death is never assumed from loss to follow-up (MortalityRules.outcomeProblem); (2) the certified cause is entered by a certifier and coded by a different person, and a reviewer
 * who is neither checks discrepancies; (3) the code comes from a published terminology release of a system meant for causes of death, named explicitly by the coder (no default system), and the
 * system, version and edition are stored with the code so an ICD-10 version is never lost or conflated; (4) a correction of an outcome, certificate or code is a new event that names what it
 * supersedes and why (a stale correction is refused), never an overwrite; (5) the report is aggregate only, with small-cell suppression, and a missing figure is null, never zero.
 * Gaps: the report is computed live from the current events (it is not a stored snapshot), and the governed export with approval (the export engine) is not connected to this report.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MortalityService {
    static final String PURPOSE_NAME = "mortality_surveillance";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("mortality_officer"), PURPOSE, false);
    public static final Gate.Requirement CERTIFY = Gate.Requirement.of(Set.of("death_certifier"), PURPOSE, false);
    public static final Gate.Requirement CODE = Gate.Requirement.of(Set.of("mortality_coder"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("clinical_reviewer", "mortality_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("mortality_officer", "death_certifier", "mortality_coder", "clinical_reviewer"), PURPOSE, false);
    public static final Gate.Requirement CAUSE_READ = Gate.Requirement.of(Set.of("death_certifier", "mortality_coder", "clinical_reviewer"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("mortality_officer", "clinical_reviewer"), PURPOSE, false);

    public record OutcomeView(UUID outcomeId, String outcome, Instant eventTime, String evidenceKind, String evidenceRef, int sourceVersion, UUID supersedes, String reasonCode, String actor, Instant at) {}
    public record LineView(String section, int lineNo, String text, Integer intervalValue, String intervalUnit) {}
    /** For a reader without cause-of-death access, the certificate is listed as existing but its content is empty and the structured fields are null. */
    public record CertificateView(UUID certificateId, String certifier, String certifierRef, String manner, String pregnancy, String autopsy, List<LineView> lines, UUID supersedes, String reasonCode, Instant certifiedAt, boolean current) {}
    public record CodingView(UUID codingId, UUID certificateId, UUID releaseId, String systemUri, String codeVersion, String edition, String underlyingCauseCode, String causeDisplay, List<String> contributing,
        String coder, UUID supersedes, String reasonCode, Instant codedAt, boolean current) {}
    public record ReviewView(UUID reviewId, String finding, String reviewRef, String actor, Instant at) {}
    public record RecordView(UUID recordId, String recordRef, UUID episodeId, String patientLink, String conditionCode, String status, String outcome, Instant eventTime, boolean causeRestricted,
        List<OutcomeView> outcomes, List<CertificateView> certificates, List<CodingView> codings, List<String> discrepancies, ReviewView latestReview, String recordedBy, Instant createdAt) {}
    public record Summary(UUID recordId, String recordRef, String outcome, Instant eventTime, String status, List<String> discrepancies, Instant createdAt) {}
    public record CauseRow(String systemUri, String codeVersion, String category, Long deaths, boolean suppressed) {}
    /** outcomeCompletenessPercent is null when there are no episodes or a figure is suppressed. Lost to follow-up is its own count and is never added to deaths. */
    public record Report(String definitionVersion, Instant sourceWatermark, String freshness, List<Disclosure.Figure> figures, Double outcomeCompletenessPercent, long openDiscrepancies, List<CauseRow> byCause) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public MortalityService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static Instant micro(Instant i) { return i.truncatedTo(ChronoUnit.MICROS); }

    // ------------------------------------------------------------------ state
    private record Head(UUID recordId, String recordRef, UUID episodeId, String patientLink, String recordedBy, Instant createdAt) {}
    private record State(Head head, List<OutcomeView> outcomes, List<CertificateView> certificates, List<CodingView> codings, ReviewView review) {
        OutcomeView outcome() { return outcomes.getLast(); }
        CertificateView certificate() { return certificates.isEmpty() ? null : certificates.getLast(); }
        CodingView coding() { return codings.isEmpty() ? null : codings.getLast(); }
        boolean coded() { return certificate() != null && coding() != null && coding().certificateId().equals(certificate().certificateId()); }
        List<String> discrepancies() { return MortalityRules.discrepancies(outcome().outcome(), certificate() != null, coded()); }
        Instant lastChange() {
            Instant t = outcome().at();
            if (certificate() != null && certificate().certifiedAt().isAfter(t)) t = certificate().certifiedAt();
            if (coding() != null && coding().codedAt().isAfter(t)) t = coding().codedAt();
            return t;
        }
        String status() {
            boolean reviewed = review != null && review.at().isAfter(lastChange());
            return MortalityRules.status(outcome().outcome(), certificate() != null, coded(), reviewed, !discrepancies().isEmpty());
        }
    }

    private State state(UUID t, UUID id) {
        var head = db.query("select record_id,record_ref,episode_id,patient_link,recorded_by,created_at from mort_record where tenant_id=? and record_id=?",
            (rs, n) -> new Head(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()), t, id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        var outcomes = db.query("select outcome_id,outcome,event_time,evidence_kind,evidence_ref,source_version,supersedes_outcome_id,reason_code,actor,occurred_at from mort_outcome where tenant_id=? and record_id=? order by seq",
            (rs, n) -> new OutcomeView(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getTimestamp(10).toInstant()), t, id);
        var certs = db.query("select certificate_id,certifier,certifier_ref,manner,pregnancy,autopsy,supersedes_certificate_id,reason_code,certified_at from mort_certificate where tenant_id=? and record_id=? order by seq",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getTimestamp(9).toInstant() }, t, id);
        List<CertificateView> certificates = new ArrayList<>();
        for (int i = 0; i < certs.size(); i++) {
            Object[] c = certs.get(i);
            var lines = db.query("select section,line_no,condition_text,interval_value,interval_unit from mort_certificate_line where tenant_id=? and certificate_id=? order by section,line_no",
                (rs, n) -> new LineView(rs.getString(1), rs.getInt(2), rs.getString(3), (Integer) rs.getObject(4), rs.getString(5)), t, c[0]);
            certificates.add(new CertificateView((UUID) c[0], (String) c[1], (String) c[2], (String) c[3], (String) c[4], (String) c[5], lines, (UUID) c[6], (String) c[7], (Instant) c[8], i == certs.size() - 1));
        }
        var cods = db.query("select c.coding_id,c.certificate_id,c.release_id,c.system_uri,c.code_version,c.edition,c.underlying_cause_code,c.coder,c.supersedes_coding_id,c.reason_code,c.coded_at,"
            + "(select k.display from terminology_code k where k.tenant_id=c.tenant_id and k.release_id=c.release_id and k.code=c.underlying_cause_code order by k.language limit 1) from mort_coding c where c.tenant_id=? and c.record_id=? order by c.seq",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getObject(9, UUID.class), rs.getString(10),
                rs.getTimestamp(11).toInstant(), rs.getString(12) }, t, id);
        List<CodingView> codings = new ArrayList<>();
        for (int i = 0; i < cods.size(); i++) {
            Object[] c = cods.get(i);
            List<String> more = db.queryForList("select code from mort_coding_contributing where tenant_id=? and coding_id=? order by code", String.class, t, c[0]);
            codings.add(new CodingView((UUID) c[0], (UUID) c[1], (UUID) c[2], (String) c[3], (String) c[4], (String) c[5], (String) c[6], (String) c[11], more, (String) c[7], (UUID) c[8], (String) c[9], (Instant) c[10], i == cods.size() - 1));
        }
        var rev = db.query("select review_id,finding,review_ref,actor,reviewed_at from mort_review where tenant_id=? and record_id=? order by seq desc limit 1",
            (rs, n) -> new ReviewView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), t, id);
        return new State(head.getFirst(), outcomes, certificates, codings, rev.isEmpty() ? null : rev.getFirst());
    }

    private RecordView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        State s = state(t, id);
        boolean cause = gate.can(p, CAUSE_READ);
        String condition = db.queryForList("select condition_code from disease_episode where tenant_id=? and episode_id=?", String.class, t, s.head().episodeId()).stream().findFirst().orElse(null);
        List<CertificateView> certs = cause ? s.certificates() : s.certificates().stream().map(c -> new CertificateView(c.certificateId(), null, null, null, null, null, List.of(), c.supersedes(), c.reasonCode(), c.certifiedAt(), c.current())).toList();
        List<CodingView> cods = cause ? s.codings() : s.codings().stream().map(c -> new CodingView(c.codingId(), c.certificateId(), c.releaseId(), c.systemUri(), c.codeVersion(), c.edition(), null, null, List.of(), null, c.supersedes(), c.reasonCode(), c.codedAt(), c.current())).toList();
        OutcomeView o = s.outcome();
        return new RecordView(id, s.head().recordRef(), s.head().episodeId(), s.head().patientLink(), condition, s.status(), o.outcome(), o.eventTime(), !cause, s.outcomes(), certs, cods, s.discrepancies(), s.review(), s.head().recordedBy(), s.head().createdAt());
    }

    // ------------------------------------------------------------------ commands
    /** Receives verified discharge or death evidence for one disease episode of this tenant and opens the record. The person link is taken from the episode, never typed in. */
    @Transactional
    public RecordView receive(Principal p, UUID recordId, String recordRef, UUID episodeId, UUID outcomeId, String outcome, Instant eventTime, String evidenceKind, String evidenceRef, Integer sourceVersion) {
        gate.require(p, "MORTALITY_RECEIVE", RECEIVE);
        Check.required(recordId, "recordId"); Check.match(recordRef, Check.CODE, "recordRef"); Check.required(episodeId, "episodeId"); Check.required(outcomeId, "outcomeId");
        Check.in(outcome, MortalityRules.OUTCOMES, "outcome"); Check.required(eventTime, "eventTime"); Check.in(evidenceKind, MortalityRules.EVIDENCE_KINDS, "evidenceKind"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        if (sourceVersion == null || sourceVersion < 1) throw new IllegalArgumentException("Invalid sourceVersion");
        UUID t = p.scope().tenantId();
        var prior = db.query("select r.record_ref,r.episode_id,o.outcome_id,o.outcome,o.event_time,o.evidence_kind,o.evidence_ref,o.source_version from mort_record r join mort_outcome o on o.tenant_id=r.tenant_id and o.record_id=r.record_id"
            + " where r.tenant_id=? and r.record_id=? and o.supersedes_outcome_id is null",
            (rs, n) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), rs.getInt(8) }, t, recordId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(recordRef) && o[1].equals(episodeId) && o[2].equals(outcomeId) && o[3].equals(outcome) && micro((Instant) o[4]).equals(micro(eventTime)) && o[5].equals(evidenceKind) && o[6].equals(evidenceRef) && o[7].equals(sourceVersion)) return view(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        var link = db.queryForList("select patient_link from disease_episode where tenant_id=? and episode_id=?", String.class, t, episodeId);
        if (link.isEmpty()) throw new FoundationExceptions.Missing();
        if (!db.queryForList("select 1 from mort_record where tenant_id=? and record_ref=?", Integer.class, t, recordRef).isEmpty()) throw new FoundationExceptions.Conflict("RECORD_REF_EXISTS");
        if (!db.queryForList("select 1 from mort_record where tenant_id=? and episode_id=?", Integer.class, t, episodeId).isEmpty()) throw new FoundationExceptions.Conflict("EPISODE_ALREADY_HAS_RECORD");
        if (!db.queryForList("select 1 from mort_outcome where tenant_id=? and outcome_id=?", Integer.class, t, outcomeId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        String problem = MortalityRules.outcomeProblem(outcome, evidenceKind);
        if (problem != null) throw gate.reject(p, "MORTALITY_RECEIVE", "mort_record", recordId.toString(), PURPOSE_NAME, problem);
        if (eventTime.isAfter(Instant.now().plusSeconds(300))) throw gate.reject(p, "MORTALITY_RECEIVE", "mort_record", recordId.toString(), PURPOSE_NAME, "EVENT_IN_FUTURE");
        db.update("insert into mort_record(tenant_id,record_id,record_ref,episode_id,patient_link,recorded_by) values (?,?,?,?,?,?)", t, recordId, recordRef, episodeId, link.getFirst(), p.actor());
        db.update("insert into mort_outcome(tenant_id,outcome_id,record_id,outcome,event_time,evidence_kind,evidence_ref,source_version,actor) values (?,?,?,?,?,?,?,?,?)",
            t, outcomeId, recordId, outcome, Timestamp.from(micro(eventTime)), evidenceKind, evidenceRef, sourceVersion, p.actor());
        audit.record(p, "MORTALITY_RECEIVE", "mort_record", recordId.toString(), PURPOSE_NAME, "RECEIVED");
        return view(p, recordId);
    }

    /** A correction of the outcome. It names the outcome it supersedes (which must still be the current one) and a reason; the source version must be higher than the current one. */
    @Transactional
    public RecordView correctOutcome(Principal p, UUID recordId, UUID outcomeId, UUID supersedesOutcomeId, String outcome, Instant eventTime, String evidenceKind, String evidenceRef, Integer sourceVersion, String reasonCode) {
        gate.require(p, "MORTALITY_CORRECT", RECEIVE);
        Check.required(outcomeId, "outcomeId"); Check.required(supersedesOutcomeId, "supersedesOutcomeId"); Check.in(outcome, MortalityRules.OUTCOMES, "outcome"); Check.required(eventTime, "eventTime");
        Check.in(evidenceKind, MortalityRules.EVIDENCE_KINDS, "evidenceKind"); Check.match(evidenceRef, Check.REF, "evidenceRef"); Check.match(reasonCode, Check.CODE, "reasonCode");
        if (sourceVersion == null || sourceVersion < 1) throw new IllegalArgumentException("Invalid sourceVersion");
        UUID t = p.scope().tenantId();
        State s = state(t, recordId);
        var prior = db.query("select record_id,outcome,event_time,evidence_kind,evidence_ref,source_version,supersedes_outcome_id,reason_code from mort_outcome where tenant_id=? and outcome_id=?",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getObject(7, UUID.class), rs.getString(8) }, t, outcomeId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(recordId) && o[1].equals(outcome) && micro((Instant) o[2]).equals(micro(eventTime)) && o[3].equals(evidenceKind) && o[4].equals(evidenceRef) && o[5].equals(sourceVersion) && supersedesOutcomeId.equals(o[6]) && reasonCode.equals(o[7])) return view(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!s.outcome().outcomeId().equals(supersedesOutcomeId)) throw new FoundationExceptions.Conflict("STALE_CORRECTION");
        if (sourceVersion <= s.outcome().sourceVersion()) throw gate.reject(p, "MORTALITY_CORRECT", "mort_record", recordId.toString(), PURPOSE_NAME, "STALE_SOURCE_VERSION");
        String problem = MortalityRules.outcomeProblem(outcome, evidenceKind);
        if (problem != null) throw gate.reject(p, "MORTALITY_CORRECT", "mort_record", recordId.toString(), PURPOSE_NAME, problem);
        if (eventTime.isAfter(Instant.now().plusSeconds(300))) throw gate.reject(p, "MORTALITY_CORRECT", "mort_record", recordId.toString(), PURPOSE_NAME, "EVENT_IN_FUTURE");
        db.update("insert into mort_outcome(tenant_id,outcome_id,record_id,outcome,event_time,evidence_kind,evidence_ref,source_version,supersedes_outcome_id,reason_code,actor) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, outcomeId, recordId, outcome, Timestamp.from(micro(eventTime)), evidenceKind, evidenceRef, sourceVersion, supersedesOutcomeId, reasonCode, p.actor());
        audit.record(p, "MORTALITY_CORRECT", "mort_record", recordId.toString(), PURPOSE_NAME, "OUTCOME_CORRECTED");
        return view(p, recordId);
    }

    /** The certified cause of death, entered by a certifier for a record whose current outcome is death. Never coded here, and never by someone who has coded this record. */
    @Transactional
    public RecordView certify(Principal p, UUID recordId, UUID certificateId, UUID supersedesCertificateId, String reasonCode, String certifierRef, String manner, String pregnancy, String autopsy, List<MortalityRules.Line> lines) {
        gate.require(p, "MORTALITY_CERTIFY", CERTIFY);
        Check.required(certificateId, "certificateId"); Check.match(certifierRef, Check.REF, "certifierRef");
        Check.in(manner, MccdDefinition.MANNERS, "manner"); Check.in(pregnancy, MccdDefinition.PREGNANCY, "pregnancy"); Check.in(autopsy, MccdDefinition.AUTOPSY, "autopsy");
        if ((supersedesCertificateId == null) != (reasonCode == null)) throw new IllegalArgumentException("Invalid correction");
        if (reasonCode != null) Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        State s = state(t, recordId);
        var prior = s.certificates().stream().filter(c -> c.certificateId().equals(certificateId)).findFirst();
        if (prior.isPresent()) {
            CertificateView c = prior.get();
            List<MortalityRules.Line> have = c.lines().stream().map(l -> new MortalityRules.Line(l.section(), l.lineNo(), l.text(), l.intervalValue(), l.intervalUnit())).toList();
            if (c.certifier().equals(p.actor()) && Objects.equals(c.certifierRef(), certifierRef) && Objects.equals(c.manner(), manner) && Objects.equals(c.pregnancy(), pregnancy) && Objects.equals(c.autopsy(), autopsy)
                && Objects.equals(c.supersedes(), supersedesCertificateId) && Objects.equals(c.reasonCode(), reasonCode) && have.equals(lines == null ? null : lines.stream().sorted(Comparator.comparing(MortalityRules.Line::section).thenComparing(MortalityRules.Line::lineNo)).toList())) return view(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from mort_certificate where tenant_id=? and certificate_id=?", Integer.class, t, certificateId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        if (!"DIED".equals(s.outcome().outcome())) throw gate.reject(p, "MORTALITY_CERTIFY", "mort_record", recordId.toString(), PURPOSE_NAME, "CERTIFICATE_REQUIRES_DEATH_OUTCOME");
        if (s.codings().stream().anyMatch(c -> c.coder().equals(p.actor()))) throw gate.reject(p, "MORTALITY_CERTIFY", "mort_record", recordId.toString(), PURPOSE_NAME, "CERTIFIER_IS_CODER");
        CertificateView cur = s.certificate();
        if (cur == null && supersedesCertificateId != null) throw new FoundationExceptions.Conflict("STALE_CORRECTION");
        if (cur != null && supersedesCertificateId == null) throw new FoundationExceptions.Conflict("CERTIFICATE_EXISTS");
        if (cur != null && !cur.certificateId().equals(supersedesCertificateId)) throw new FoundationExceptions.Conflict("STALE_CORRECTION");
        String problem = MortalityRules.certificateProblem(lines);
        if (problem != null) throw gate.reject(p, "MORTALITY_CERTIFY", "mort_record", recordId.toString(), PURPOSE_NAME, problem);
        db.update("insert into mort_certificate(tenant_id,certificate_id,record_id,certifier,certifier_ref,manner,pregnancy,autopsy,supersedes_certificate_id,reason_code) values (?,?,?,?,?,?,?,?,?,?)",
            t, certificateId, recordId, p.actor(), certifierRef, manner, pregnancy, autopsy, supersedesCertificateId, reasonCode);
        for (MortalityRules.Line l : lines) {
            db.update("insert into mort_certificate_line(tenant_id,certificate_id,section,line_no,condition_text,interval_value,interval_unit) values (?,?,?,?,?,?,?)",
                t, certificateId, l.section(), l.lineNo(), l.text().trim(), l.intervalValue(), l.intervalUnit());
        }
        audit.record(p, "MORTALITY_CERTIFY", "mort_record", recordId.toString(), PURPOSE_NAME, cur == null ? "CERTIFIED" : "CERTIFICATE_CORRECTED");
        return view(p, recordId);
    }

    /**
     * Assigns the underlying cause code (and optional contributing codes) to the current certificate. The coder names the terminology release: its system must be one meant for causes of death, it
     * must have been published, and every code must exist in it. The coder can never be a person who certified this record.
     */
    @Transactional
    public RecordView code(Principal p, UUID recordId, UUID codingId, UUID certificateId, UUID releaseId, UUID supersedesCodingId, String reasonCode, String underlyingCauseCode, List<String> contributing) {
        gate.require(p, "MORTALITY_CODE", CODE);
        Check.required(codingId, "codingId"); Check.required(certificateId, "certificateId"); Check.required(releaseId, "releaseId"); Check.match(underlyingCauseCode, Check.CODE, "underlyingCauseCode");
        List<String> extra = contributing == null ? List.of() : contributing.stream().distinct().sorted().toList();
        if (extra.size() > MortalityRules.MAX_CONTRIBUTING || extra.contains(underlyingCauseCode)) throw new IllegalArgumentException("Invalid contributing");
        for (String c : extra) Check.match(c, Check.CODE, "contributing");
        if ((supersedesCodingId == null) != (reasonCode == null)) throw new IllegalArgumentException("Invalid correction");
        if (reasonCode != null) Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        State s = state(t, recordId);
        var prior = s.codings().stream().filter(c -> c.codingId().equals(codingId)).findFirst();
        if (prior.isPresent()) {
            CodingView c = prior.get();
            if (c.coder().equals(p.actor()) && c.certificateId().equals(certificateId) && c.releaseId().equals(releaseId) && c.underlyingCauseCode().equals(underlyingCauseCode) && c.contributing().equals(extra)
                && Objects.equals(c.supersedes(), supersedesCodingId) && Objects.equals(c.reasonCode(), reasonCode)) return view(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from mort_coding where tenant_id=? and coding_id=?", Integer.class, t, codingId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        CertificateView cert = s.certificate();
        if (cert == null) throw gate.reject(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, "CERTIFICATE_REQUIRED");
        if (s.certificates().stream().anyMatch(c -> c.certifier().equals(p.actor()))) throw gate.reject(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, "CODER_IS_CERTIFIER");
        if (!cert.certificateId().equals(certificateId)) throw gate.reject(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, "CERTIFICATE_NOT_CURRENT");
        CodingView cur = s.coding();
        if (cur == null && supersedesCodingId != null) throw new FoundationExceptions.Conflict("STALE_CORRECTION");
        if (cur != null && supersedesCodingId == null) throw new FoundationExceptions.Conflict("CODING_EXISTS");
        if (cur != null && !cur.codingId().equals(supersedesCodingId)) throw new FoundationExceptions.Conflict("STALE_CORRECTION");
        var rel = db.query("select system_uri,version,edition from terminology_release where tenant_id=? and release_id=?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) }, t, releaseId);
        if (rel.isEmpty()) throw new FoundationExceptions.Missing();
        String[] r = rel.getFirst();
        if (!MortalityRules.CAUSE_SYSTEMS.contains(r[0])) throw gate.reject(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, "CODE_SYSTEM_NOT_FOR_CAUSE_OF_DEATH");
        if (db.queryForList("select 1 from terminology_active where tenant_id=? and release_id=?", Integer.class, t, releaseId).isEmpty()) throw gate.reject(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, "RELEASE_NOT_PUBLISHED");
        List<String> all = new ArrayList<>(extra); all.add(underlyingCauseCode);
        for (String c : all) {
            if (db.queryForList("select 1 from terminology_code where tenant_id=? and release_id=? and code=?", Integer.class, t, releaseId, c).isEmpty()) throw gate.reject(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, "CODE_NOT_IN_RELEASE");
        }
        db.update("insert into mort_coding(tenant_id,coding_id,record_id,certificate_id,release_id,system_uri,code_version,edition,underlying_cause_code,coder,supersedes_coding_id,reason_code) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, codingId, recordId, certificateId, releaseId, r[0], r[1], r[2], underlyingCauseCode, p.actor(), supersedesCodingId, reasonCode);
        for (String c : extra) db.update("insert into mort_coding_contributing(tenant_id,coding_id,code) values (?,?,?)", t, codingId, c);
        audit.record(p, "MORTALITY_CODE", "mort_record", recordId.toString(), PURPOSE_NAME, cur == null ? "CODED" : "CODING_CORRECTED");
        return view(p, recordId);
    }

    /** Records the independent review of discrepancies. The reviewer cannot be the certifier, a coder or the person who recorded the current outcome. */
    @Transactional
    public RecordView review(Principal p, UUID recordId, UUID reviewId, String finding, String reviewRef) {
        gate.require(p, "MORTALITY_REVIEW", REVIEW);
        Check.required(reviewId, "reviewId"); Check.in(finding, MortalityRules.FINDINGS, "finding"); Check.match(reviewRef, Check.REF, "reviewRef");
        UUID t = p.scope().tenantId();
        State s = state(t, recordId);
        var prior = db.query("select record_id,finding,review_ref,actor from mort_review where tenant_id=? and review_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4) }, t, reviewId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(recordId) && o[1].equals(finding) && o[2].equals(reviewRef) && o[3].equals(p.actor())) return view(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        boolean involved = s.certificates().stream().anyMatch(c -> c.certifier().equals(p.actor())) || s.codings().stream().anyMatch(c -> c.coder().equals(p.actor())) || s.outcome().actor().equals(p.actor());
        if (involved) throw gate.reject(p, "MORTALITY_REVIEW", "mort_record", recordId.toString(), PURPOSE_NAME, "REVIEWER_NOT_INDEPENDENT");
        boolean open = !s.discrepancies().isEmpty();
        if (finding.equals("DISCREPANCY_REFERRED") && !open) throw gate.reject(p, "MORTALITY_REVIEW", "mort_record", recordId.toString(), PURPOSE_NAME, "NO_DISCREPANCY_TO_REFER");
        if (!finding.equals("DISCREPANCY_REFERRED") && open) throw gate.reject(p, "MORTALITY_REVIEW", "mort_record", recordId.toString(), PURPOSE_NAME, "DISCREPANCIES_STILL_OPEN");
        db.update("insert into mort_review(tenant_id,review_id,record_id,finding,review_ref,actor) values (?,?,?,?,?,?)", t, reviewId, recordId, finding, reviewRef, p.actor());
        audit.record(p, "MORTALITY_REVIEW", "mort_record", recordId.toString(), PURPOSE_NAME, finding);
        return view(p, recordId);
    }

    // ------------------------------------------------------------------ reads (each open of a record and each list is audited, so these are not read-only transactions)
    @Transactional
    public RecordView detail(Principal p, UUID id) {
        gate.require(p, "MORTALITY_VIEW", READ);
        RecordView v = view(p, id);
        audit.record(p, "MORTALITY_VIEW", "mort_record", id.toString(), PURPOSE_NAME, "VIEWED");
        return v;
    }

    /** A summary only: reference, outcome, stage and exceptions. No person link and no cause of death. */
    /** Every matching record, read page by page; the web reads recordsPage. */
    @Transactional
    public List<Summary> records(Principal p, String status) { return Keyset.all((c, n) -> recordsPage(p, status, c, n)); }

    @Transactional
    public Keyset.Page<Summary> recordsPage(Principal p, String status, String cursor, Integer limit) {
        gate.require(p, "MORTALITY_LIST", READ);
        UUID t = p.scope().tenantId();
        // The status is derived per record, so the page is filled after the status filter (Keyset.filled): an older matching record is never hidden behind newer non-matching ones.
        boolean filtered = status != null && !status.isBlank();
        var pg = Keyset.filled(cursor, limit, (c, n) -> Keyset.ofIds(db, "mort_record", "record_id", "created_at", "", t, new Object[0], c, n, id -> {
            State s = state(t, id);
            return new Summary(id, s.head().recordRef(), s.outcome().outcome(), s.outcome().eventTime(), s.status(), s.discrepancies(), s.head().createdAt());
        }), s -> !filtered || s.status().equals(status));
        audit.record(p, "MORTALITY_LIST", "mort_record", "list", PURPOSE_NAME, "LISTED");
        return pg;
    }

    @Transactional
    public MccdDefinition.Definition definition(Principal p) { gate.require(p, "MORTALITY_DEFINITION", READ); return MccdDefinition.definition(); }

    /**
     * The facility of an episode or a mortality record: records carry no facility of their own, so it is the facility of the first case signal still linked to the episode (links are append-only;
     * a later UNLINKED removes one). An episode with no linked signal belongs to no facility and is outside every facility roll-up. Alias {@code e} must expose tenant_id and episode_id.
     */
    public static final String EPISODE_FACILITY = "(select s.facility_id from episode_signal_link k join case_signal s on s.tenant_id=k.tenant_id and s.signal_id=k.signal_id where k.tenant_id=e.tenant_id and k.episode_id=e.episode_id and k.action='LINKED'"
        + " and not exists(select 1 from episode_signal_link u where u.tenant_id=k.tenant_id and u.episode_id=k.episode_id and u.signal_id=k.signal_id and u.action='UNLINKED' and u.seq>k.seq) order by k.seq limit 1)";

    /** Narrows a roll-up to the episodes that ever had a signal of these facilities (binds: tenant, facilities), so that {@link #EPISODE_FACILITY} is not worked out for every episode of the country. */
    public static final String EPISODE_NEAR = "e.episode_id in (select k.episode_id from case_signal s join episode_signal_link k on k.tenant_id=s.tenant_id and k.signal_id=s.signal_id where s.tenant_id=? and s.facility_id=any(?::uuid[]))";

    /** Completeness gaps for exactly these facilities. Null counts mean no mortality or episode data exists there (unknown, never zero). */
    public record FacilityFigures(Instant watermark, Long outcomesMissing, Long deathsUncoded) {}

    /** For roll-up dashboards that enforce their own authorisation. An empty set reads nothing (never the whole tenant). Aggregates only: no person link, no cause of death. */
    @Transactional(readOnly = true)
    public FacilityFigures figuresForFacilities(Principal p, Set<UUID> facilities) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId();
        UUID[] fac = (facilities == null ? Set.<UUID>of() : facilities).toArray(UUID[]::new);
        if (fac.length == 0) return new FacilityFigures(null, null, null);
        Object[] ep = db.queryForObject("select count(*), count(*) filter (where not exists(select 1 from mort_record r where r.tenant_id=e.tenant_id and r.episode_id=e.episode_id)), max(e.opened_at) from disease_episode e where e.tenant_id=? and " + EPISODE_NEAR + " and " + EPISODE_FACILITY + " = any(?::uuid[])",
            (rs, n) -> new Object[] { rs.getLong(1), rs.getLong(2), rs.getTimestamp(3) }, t, t, fac, fac);
        Object[] rec = db.queryForObject("select count(*), count(*) filter (where cur='DIED' and not coded), max(at) from (select (select o.outcome from mort_outcome o where o.tenant_id=e.tenant_id and o.record_id=r.record_id order by o.seq desc limit 1) cur,"
            + " (select o.occurred_at from mort_outcome o where o.tenant_id=e.tenant_id and o.record_id=r.record_id order by o.seq desc limit 1) at,"
            + " coalesce((select c.certificate_id from mort_certificate c where c.tenant_id=e.tenant_id and c.record_id=r.record_id order by c.seq desc limit 1) = (select k.certificate_id from mort_coding k where k.tenant_id=e.tenant_id and k.record_id=r.record_id order by k.seq desc limit 1), false) coded"
            + " from mort_record r join disease_episode e on e.tenant_id=r.tenant_id and e.episode_id=r.episode_id where r.tenant_id=? and " + EPISODE_NEAR + " and " + EPISODE_FACILITY + " = any(?::uuid[])) x",
            (rs, n) -> new Object[] { rs.getLong(1), rs.getLong(2), rs.getTimestamp(3) }, t, t, fac, fac);
        long episodes = (long) ep[0], records = (long) rec[0];
        if (episodes == 0 && records == 0) return new FacilityFigures(null, null, null);
        java.sql.Timestamp a = (java.sql.Timestamp) ep[2], b = (java.sql.Timestamp) rec[2];
        java.sql.Timestamp mark = a == null ? b : b == null ? a : (a.after(b) ? a : b);
        return new FacilityFigures(mark == null ? null : mark.toInstant(), episodes == 0 ? null : (Long) ep[1], records == 0 ? null : (Long) rec[1]);
    }

    /** Aggregates only. The period filters the event time of the current outcome. */
    @Transactional
    public Report report(Principal p, Instant from, Instant to) {
        gate.require(p, "MORTALITY_REPORT", REPORT);
        return com.opeshealth.medisentria.foundation.KeptFigures.read(p, "mortality" + "|" + from + "|" + to, () -> count(p, from, to));
    }
    private Report count(Principal p, Instant from, Instant to) {
        UUID t = p.scope().tenantId();
        long episodes = db.queryForObject("select count(*) from disease_episode where tenant_id=?", Long.class, t);
        long received = 0, died = 0, lost = 0, alive = 0, transferred = 0, coded = 0, awaiting = 0, open = 0;
        Map<String, Long> causes = new TreeMap<>();
        // The current state of every record (its last outcome, certificate and coding), counted in groups by the database: the register can hold far more records than may be read one by one.
        record Group(String outcome, boolean certificate, boolean coded, String system, String version, String code, long records, Instant at) {}
        java.sql.Timestamp since = from == null ? null : java.sql.Timestamp.from(from), until = to == null ? null : java.sql.Timestamp.from(to);
        var groups = db.query("select o.outcome,c.certificate_id is not null,coalesce(d.certificate_id=c.certificate_id,false) as coded,case when d.certificate_id=c.certificate_id then d.system_uri end,case when d.certificate_id=c.certificate_id then d.code_version end,"
            + "case when d.certificate_id=c.certificate_id then d.underlying_cause_code end,count(*),max(o.occurred_at) from mort_record m"
            + " join lateral (select x.outcome,x.event_time,x.occurred_at from mort_outcome x where x.tenant_id=m.tenant_id and x.record_id=m.record_id order by x.seq desc limit 1) o on true"
            + " left join lateral (select x.certificate_id from mort_certificate x where x.tenant_id=m.tenant_id and x.record_id=m.record_id order by x.seq desc limit 1) c on true"
            + " left join lateral (select x.certificate_id,x.system_uri,x.code_version,x.underlying_cause_code from mort_coding x where x.tenant_id=m.tenant_id and x.record_id=m.record_id order by x.seq desc limit 1) d on true"
            + " where m.tenant_id=? and (?::timestamptz is null or o.event_time>=?::timestamptz) and (?::timestamptz is null or o.event_time<?::timestamptz) group by 1,2,3,4,5,6",
            (rs, k) -> new Group(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getLong(7), rs.getTimestamp(8).toInstant()), t, since, since, until, until);
        Instant watermark = null;
        for (Group g : groups) {
            received += g.records();
            if (watermark == null || g.at().isAfter(watermark)) watermark = g.at();
            open += g.records() * MortalityRules.discrepancies(g.outcome(), g.certificate(), g.coded()).size();
            switch (g.outcome()) {
                case "DIED" -> { died += g.records(); if (g.coded()) { coded += g.records(); causes.merge(g.system() + "|" + g.version() + "|" + MortalityRules.category(g.system(), g.code()), g.records(), Long::sum); } else awaiting += g.records(); }
                case "LOST_TO_FOLLOW_UP" -> lost += g.records();
                case "TRANSFERRED" -> transferred += g.records();
                default -> alive += g.records();
            }
        }
        Map<String, Long> raw = new LinkedHashMap<>();
        raw.put("MORTALITY_EPISODES", episodes == 0 ? null : episodes);
        raw.put("MORTALITY_OUTCOMES_RECEIVED", received); raw.put("MORTALITY_DEATHS", died); raw.put("MORTALITY_DEATHS_CAUSE_CODED", coded); raw.put("MORTALITY_DEATHS_AWAITING_CODING", awaiting);
        raw.put("MORTALITY_LOST_TO_FOLLOW_UP", lost); raw.put("MORTALITY_DISCHARGED_ALIVE", alive); raw.put("MORTALITY_TRANSFERRED", transferred);
        int threshold = Settings.smallCountThreshold(db, t);
        List<Disclosure.Figure> figures = Disclosure.apply(raw, threshold);
        Map<String, Disclosure.Figure> byKey = new HashMap<>();
        figures.forEach(f -> byKey.put(f.key(), f));
        Disclosure.Figure ep = byKey.get("MORTALITY_EPISODES"), rc = byKey.get("MORTALITY_OUTCOMES_RECEIVED");
        Double completeness = ep.value() == null || rc.value() == null || ep.value() == 0 ? null : Math.round(Math.min(100.0, rc.value() * 100.0 / ep.value()) * 10) / 10.0;
        List<CauseRow> rows = new ArrayList<>();
        MortalityRules.suppress(causes, threshold).forEach((k, v) -> { String[] x = k.split("\\|"); rows.add(new CauseRow(x[0], x[1], x[2], v, v == null)); });
        return new Report(MccdDefinition.VERSION + "/mortality-report-1", watermark, Disclosure.freshness(watermark, Instant.now(), Settings.feedStaleAfter(db, t)), figures, completeness, open, rows);
    }
}
