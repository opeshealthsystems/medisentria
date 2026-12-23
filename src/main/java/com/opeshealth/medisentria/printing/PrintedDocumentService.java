package com.opeshealth.medisentria.printing;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.access.Capabilities;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.settings.CountryProfile;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Register of printed and downloaded documents. The content stays in the browser: the server keeps the number, the kind, the period, the place and a fingerprint, and records who took the document out and how.
 * The person must hold the permission that opens the same content on screen, checked at each output. A number alone tells anyone the kind, the date and whether the document still counts.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PrintedDocumentService {
    private static final String TYPE = "printed_document", PURPOSE = "document_output", LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final Pattern NUMBER = Pattern.compile("DOC-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}"), HASH = Pattern.compile("[0-9a-f]{64}"), PERIOD = Pattern.compile("[0-9]{4}-[0-9]{2}(-[0-9]{2})?/[0-9]{4}-[0-9]{2}(-[0-9]{2})?");
    static final Set<String> OUTPUTS = Set.of("PRINT", "PDF", "CSV", "FHIR");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Named kinds and the permissions that open their content. LIST, SUMMARY and RECORD are the general documents of any other page; FORM is an empty form and holds no data. */
    static final Map<String, Set<String>> KINDS = kinds();
    /** Kinds about one person or a list of people: the register never keeps a place for them. */
    static final Set<String> PERSONAL = Set.of("CASE_NOTIFICATION", "CASE_LIST", "LABORATORY_RESULT", "VACCINATION_RECORD", "VACCINATION_OVERDUE", "CIVIL_NOTICE", "CONTACT_LIST", "AUDIT_EXTRACT", "RECORD");
    private static Map<String, Set<String>> kinds() {
        Map<String, Set<String>> k = new TreeMap<>();
        k.put("NATIONAL_DASHBOARD", Set.of("dashboard.read"));
        k.put("REGION_DASHBOARD", Set.of("dashboard.region.read"));
        k.put("DISTRICT_DASHBOARD", Set.of("dashboard.district.read"));
        k.put("FACILITY_DASHBOARD", Set.of("dashboard.facility.read"));
        k.put("SURVEILLANCE_OVERVIEW", Set.of("surveillance.overview.report.read"));
        k.put("WEEKLY_BULLETIN", Set.of("surveillance.overview.report.read"));
        k.put("CASE_NOTIFICATION", Set.of("surveillance.cases.read"));
        k.put("CASE_LIST", Set.of("surveillance.cases.read"));
        k.put("OUTBREAK_SITUATION", Set.of("surveillance.outbreaks.read"));
        k.put("OUTBREAK_LIST", Set.of("surveillance.outbreaks.read"));
        k.put("LABORATORY_RESULT", Set.of("surveillance.laboratory.read"));
        k.put("LABORATORY_SUMMARY", Set.of("surveillance.laboratory.report.read"));
        k.put("MALARIA_REPORT", Set.of("programmes.malaria.report.read"));
        k.put("IMMUNISATION_REPORT", Set.of("programmes.immunisation.report.read"));
        k.put("VACCINATION_OVERDUE", Set.of("programmes.immunisation.read"));
        k.put("VACCINATION_RECORD", Set.of("programmes.immunisation.read"));
        k.put("MORTALITY_SUMMARY", Set.of("surveillance.mortality.report.read"));
        k.put("CIVIL_NOTICE", Set.of("integrations.civil-registration.read"));
        k.put("MATERNAL_SUMMARY", Set.of("programmes.maternal-health.report.read"));
        k.put("CHILD_SUMMARY", Set.of("programmes.child-health.report.read"));
        k.put("HIV_SUMMARY", Set.of("programmes.hiv.report.read"));
        k.put("TUBERCULOSIS_SUMMARY", Set.of("programmes.tuberculosis.report.read"));
        k.put("NCD_SUMMARY", Set.of("programmes.noncommunicable-diseases.report.read"));
        k.put("NTD_SUMMARY", Set.of("programmes.neglected-tropical-diseases.report.read"));
        k.put("STOCK_REPORT", Set.of("logistics.commodities.report.read"));
        k.put("COLD_CHAIN_REPORT", Set.of("logistics.cold-chain.report.read"));
        k.put("EMERGENCY_SITUATION", Set.of("emergencies.coordination.read"));
        k.put("MEDICINE_SAFETY_REPORT", Set.of("surveillance.pharmacovigilance.report.read"));
        k.put("VACCINE_SAFETY_REPORT", Set.of("surveillance.vaccine-safety.report.read"));
        k.put("PERFORMANCE_REPORT", Set.of("reports.facility-performance.report.read"));
        k.put("DATA_QUALITY_REPORT", Set.of("reports.data-quality.report.read"));
        k.put("GOVERNMENT_REPORT", Set.of("reports.facility.report.read", "reports.facility.read"));
        k.put("CONTACT_LIST", Set.of("surveillance.contacts.read"));
        k.put("AUDIT_EXTRACT", Set.of("audit-trail.read"));
        for (String general : List.of("LIST", "SUMMARY", "RECORD", "FORM")) k.put(general, Set.of());
        return Collections.unmodifiableMap(k);
    }

    public record RegisterCommand(UUID documentId, String kind, String capability, String period, String place, String language, String contentHash, String output) {}
    public record DocumentView(UUID documentId, String number, String kind, String period, String place, String language, String checkCode, Instant issuedAt, Instant withdrawnAt, List<String> outputs) {}
    /** state: GENUINE, WITHDRAWN or UNKNOWN. For an unknown number everything else is empty. */
    public record PublicAnswer(String state, String kind, Instant issuedAt, String organisation, String checkCode) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final FacilityService facilities;
    PrintedDocumentService(JdbcTemplate db, Gate gate, AuditService audit, FacilityService facilities) { this.db = db; this.gate = gate; this.audit = audit; this.facilities = facilities; }

    private static String checkCode(String hash) { return (hash.substring(0, 4) + "-" + hash.substring(4, 8)).toUpperCase(Locale.ROOT); }
    private static final String SELECT = "select d.*,(select e.occurred_at from printed_document_event e where e.tenant_id=d.tenant_id and e.document_id=d.document_id and e.event='WITHDRAWN') as withdrawn_at,"
        + "(select string_agg(distinct e.event,',') from printed_document_event e where e.tenant_id=d.tenant_id and e.document_id=d.document_id and e.event<>'WITHDRAWN') as outputs from printed_document d where d.tenant_id=? ";
    private static final RowMapper<DocumentView> MAP = (rs, i) -> new DocumentView(rs.getObject("document_id", UUID.class), rs.getString("number"), rs.getString("kind"), rs.getString("period"), rs.getString("place"), rs.getString("language"),
        checkCode(rs.getString("content_hash")), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("withdrawn_at") == null ? null : rs.getTimestamp("withdrawn_at").toInstant(), rs.getString("outputs") == null ? List.of() : List.of(rs.getString("outputs").split(",")));

    /** Registers a document the first time it leaves the platform, and records every way it leaves. The same documentId with the same content keeps its number. */
    @Transactional
    public DocumentView register(Principal p, RegisterCommand c) {
        gate.requireAuthenticated(p, "DOCUMENT_OUTPUT");
        Check.required(c, "command"); Check.required(c.documentId(), "documentId"); Check.required(c.kind(), "kind"); Check.required(c.capability(), "capability"); Check.in(c.output(), OUTPUTS, "output"); Check.in(c.language(), Set.of("en", "fr"), "language");
        Check.match(c.contentHash(), HASH, "contentHash"); if (c.period() != null) Check.match(c.period(), PERIOD, "period");
        Set<String> needs = KINDS.get(c.kind());
        if (needs == null || !Capabilities.ALL.containsKey(c.capability()) || !(c.capability().endsWith(".read")) || (!needs.isEmpty() && !needs.contains(c.capability()))) throw new IllegalArgumentException("Invalid kind");
        // Read from the grants in force now, by the same rule that opens the page.
        if (!Capabilities.effective(gate, p).contains(c.capability())) throw gate.deny(p, "DOCUMENT_OUTPUT", c.capability(), "NO_ACTIVE_GRANT", PURPOSE);
        String place = PERSONAL.contains(c.kind()) || c.place() == null || c.place().isBlank() ? null : Check.text(c.place(), 120, "place").trim();
        UUID t = p.scope().tenantId();
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "printed_document:" + t + ":" + c.documentId());
        var prior = db.query("select issued_by,content_hash,kind,number from printed_document where tenant_id=? and document_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4) }, t, c.documentId());
        String number;
        if (prior.isEmpty()) {
            int made; int tries = 0;
            do {
                number = number();
                made = db.update("insert into printed_document(tenant_id,document_id,number,kind,capability,period,place,language,content_hash,issued_by) values (?,?,?,?,?,?,?,?,?,?) on conflict (number) do nothing",
                    t, c.documentId(), number, c.kind(), c.capability(), c.period(), place, c.language(), c.contentHash(), p.actor());
            } while (made == 0 && ++tries < 5);
            if (made == 0) throw new FoundationExceptions.Unavailable("NUMBER_UNAVAILABLE");
        } else {
            String[] o = prior.getFirst();
            if (!o[0].equals(p.actor()) || !o[1].equals(c.contentHash()) || !o[2].equals(c.kind())) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
            number = o[3];
            if (one(t, c.documentId()).withdrawnAt() != null) throw gate.reject(p, "DOCUMENT_OUTPUT", TYPE, c.documentId().toString(), PURPOSE, "DOCUMENT_WITHDRAWN");
        }
        db.update("insert into printed_document_event(tenant_id,document_id,number,event,actor) values (?,?,?,?,?)", t, c.documentId(), number, c.output(), p.actor());
        audit.record(p, "DOCUMENT_OUTPUT", TYPE, number, PURPOSE, c.output() + ":" + c.kind());
        return one(t, c.documentId());
    }
    private DocumentView one(UUID t, UUID id) { return db.query(SELECT + "and d.document_id=?", MAP, t, id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }
    private static String number() { var s = new StringBuilder("DOC-"); for (int i = 0; i < 8; i++) { if (i == 4) s.append('-'); s.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length()))); } return s.toString(); }

    /** The caller's own documents, newest first. */
    @Transactional(readOnly = true)
    public Keyset.Page<DocumentView> mine(Principal p, String cursor, Integer limit) {
        gate.requireAuthenticated(p, "DOCUMENT_OUTPUT_LIST");
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "and d.issued_by=? and " + Keyset.seek("d.created_at", "d.document_id") + Keyset.order("d.created_at", "d.document_id") + "limit ?",
            Keyset.keyed(MAP, "created_at", "document_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId(), p.actor())), size);
    }

    /** Only the person who issued a document withdraws it; for anyone else it does not exist. */
    @Transactional
    public DocumentView withdraw(Principal p, UUID id) {
        gate.requireAuthenticated(p, "DOCUMENT_WITHDRAW");
        Check.required(id, "documentId");
        UUID t = p.scope().tenantId();
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "printed_document:" + t + ":" + id);
        if (db.queryForList("select 1 from printed_document where tenant_id=? and document_id=? and issued_by=?", Integer.class, t, id, p.actor()).isEmpty()) throw new FoundationExceptions.Missing();
        DocumentView v = one(t, id);
        if (v.withdrawnAt() != null) return v;
        db.update("insert into printed_document_event(tenant_id,document_id,number,event,actor) values (?,?,?,'WITHDRAWN',?)", t, id, v.number(), p.actor());
        audit.record(p, "DOCUMENT_WITHDRAW", TYPE, v.number(), PURPOSE, "WITHDRAWN");
        return one(t, id);
    }

    /** The registered names behind facility references the reader already holds, so that paper shows a name and not a long number. Own organisation only. */
    @Transactional(readOnly = true)
    public Map<UUID, String> facilityNames(Principal p, List<UUID> refs) {
        gate.requireAuthenticated(p, "FACILITY_NAMES");
        Check.required(refs, "refs"); if (refs.size() > 500 || refs.stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("Invalid refs");
        Map<UUID, String> out = new HashMap<>();
        if (!refs.isEmpty()) facilities.facilityAreas(p.scope(), new HashSet<>(refs)).forEach(f -> { if (f.name() != null) out.put(f.facilityRef(), f.name()); });
        return out;
    }

    // ------------------------------------------------------------------ public, no sign-in
    /** What a number alone may tell anyone. A malformed number and an unused one get the same answer. */
    @Transactional(readOnly = true)
    public PublicAnswer status(String asked) {
        PublicAnswer unknown = new PublicAnswer("UNKNOWN", null, null, null, null);
        String number = asked == null ? "" : asked.trim().toUpperCase(Locale.ROOT);
        if (!NUMBER.matcher(number).matches()) return unknown;
        db.queryForObject("select set_config('medisentria.document_number',?,true)", String.class, number);
        var profile = CountryProfile.current();
        String organisation = profile.healthAuthorityName().isBlank() ? profile.dataControllerName() : profile.healthAuthorityName();
        return db.query("select d.kind,d.created_at,d.content_hash,exists(select 1 from printed_document_event e where e.number=d.number and e.event='WITHDRAWN') as gone from printed_document d where d.number=?",
            (rs, i) -> new PublicAnswer(rs.getBoolean("gone") ? "WITHDRAWN" : "GENUINE", rs.getString("kind"), rs.getTimestamp("created_at").toInstant(), organisation, checkCode(rs.getString("content_hash"))), number).stream().findFirst().orElse(unknown);
    }
}
