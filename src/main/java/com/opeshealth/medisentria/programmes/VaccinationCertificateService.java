package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.PerformanceService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-11 vaccination certificates. The stage (test or live) comes from the configuration when a certificate is issued and never changes afterwards. Invariants: a certificate rests on a dose that is recorded and not withdrawn, has a batch and was given at a registered, open facility; how long it
 * counts comes from an approved rule; whoever recorded the dose cannot issue it; it is cancelled, never edited; and withdrawing the dose cancels it. Checking needs no personal data from here:
 * the public list holds keys and the fingerprints of cancelled certificates only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class VaccinationCertificateService {
    private static final String PURPOSE = "immunisation_programme", TYPE = "cert_certificate";
    public static final Gate.Requirement READ = ImmunisationService.READ;
    public static final Gate.Requirement ISSUE = Gate.Requirement.of(Set.of("epi_officer"), Set.of(PURPOSE), false);
    public static final Gate.Requirement PROPOSE = ImmunisationService.SCHEDULE_PROPOSE;
    public static final Gate.Requirement DECIDE = ImmunisationService.SCHEDULE_DECIDE;
    /** The place of the vaccination fields inside WHO's container, from the range left free for development. No number for real use is known here, so both stages use it (docs/release/vaccination-certificates.md). */
    static final int DEVELOPMENT_CLAIM = -1;
    private static final String LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Product(String productId, String name, String manufacturer) {}
    /** {@code validDays} null: for life. */
    public record RuleCommand(UUID ruleId, String diseaseCode, String vaccineCode, int dosesRequired, int validAfterDays, Integer validDays, boolean international, String basisRef, List<Product> products) {}
    public record RuleView(UUID ruleId, String diseaseCode, String vaccineCode, int dosesRequired, int validAfterDays, Integer validDays, boolean international, String basisRef, List<Product> products, String proposedBy, String state, boolean inForce) {}
    public record IssueCommand(UUID certificateId, UUID doseId, String productId, String institutionName, String clinicianName, String nationality, String documentType, String documentNumber, String guardianName) {}
    /** state: VALID, NOT_YET_VALID, EXPIRED or CANCELLED. {@code signedText} is the content of the QR code. */
    public record CertificateView(UUID certificateId, String number, UUID personId, UUID doseId, String diseaseCode, boolean international, String holderName, LocalDate birthDate, String sex, String nationality, String documentType,
                                  String documentNumber, String guardianName, String productName, String manufacturer, String batchRef, int doseNumber, LocalDate givenOn, String clinicianName, String institutionCode, String institutionName,
                                  LocalDate validFrom, LocalDate validTo, LocalDate issuedOn, LocalDate signatureEnds, String keyId, String fingerprint, String signedText, String state, String cancelReason, boolean test, String issuerNameEn, String issuerNameFr, String issuerCountry) {}
    /** test: this key only ever signed tests. The issuer is null for a test key. */
    public record Key(String keyId, String publicKey, boolean test, String issuerNameEn, String issuerNameFr) {}
    /** test is null while the whole installation is in the test stage: the public list says so already. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record NumberState(String state, Boolean test) {}
    public record Institution(String code, String name) {}
    /** Everything a checker needs, and nothing about any person. cancelled: the first 32 characters of the fingerprint of each cancelled certificate whose signature has not ended. */
    public record Trust(boolean configured, boolean test, Instant asOf, List<Key> keys, List<String> cancelled, List<Institution> institutions, List<Product> products) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final CertificateSigner signer;
    VaccinationCertificateService(JdbcTemplate db, Gate gate, AuditService audit, CertificateSigner signer) { this.db = db; this.gate = gate; this.audit = audit; this.signer = signer; }

    // ------------------------------------------------------------------ rules
    private static final String RULE_STATE = "coalesce((select e.state from cert_rule_event e where e.tenant_id=r.tenant_id and e.rule_id=r.rule_id),'PROPOSED')";
    /** The rule approved last for a vaccine is the one in force. */
    private static final String IN_FORCE = "(select e.rule_id from cert_rule_event e join cert_rule q on q.tenant_id=e.tenant_id and q.rule_id=e.rule_id where e.tenant_id=r.tenant_id and q.vaccine_code=r.vaccine_code and e.state='APPROVED' order by e.seq desc limit 1)=r.rule_id";
    private static final String RULE = "select r.*," + RULE_STATE + " as state,coalesce(" + IN_FORCE + ",false) as in_force from cert_rule r where r.tenant_id=? ";
    private RowMapper<RuleView> ruleMap(UUID t) {
        return (rs, i) -> new RuleView(rs.getObject("rule_id", UUID.class), rs.getString("disease_code"), rs.getString("vaccine_code"), rs.getInt("doses_required"), rs.getInt("valid_after_days"), (Integer) rs.getObject("valid_days"), rs.getBoolean("international"),
            rs.getString("basis_ref"), products(t, rs.getObject("rule_id", UUID.class)), rs.getString("proposed_by"), rs.getString("state"), rs.getBoolean("in_force"));
    }
    private List<Product> products(UUID t, UUID rule) { return db.query("select product_id,product_name,manufacturer from cert_rule_product where tenant_id=? and rule_id=? order by product_name,product_id", (rs, i) -> new Product(rs.getString(1), rs.getString(2), rs.getString(3)), t, rule); }
    private RuleView rule(UUID t, UUID id) { return db.query(RULE + "and r.rule_id=?", ruleMap(t), t, id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }

    @Transactional
    public RuleView propose(Principal p, RuleCommand c) {
        gate.require(p, "CERTIFICATE_RULE_PROPOSE", PROPOSE);
        Check.required(c, "command"); Check.required(c.ruleId(), "ruleId"); Check.match(c.diseaseCode(), Check.CODE, "diseaseCode"); Check.match(c.vaccineCode(), Check.CODE, "vaccineCode"); Check.match(c.basisRef(), Check.REF, "basisRef");
        if (c.dosesRequired() < 1 || c.dosesRequired() > 10 || c.validAfterDays() < 0 || c.validAfterDays() > 365 || (c.validDays() != null && (c.validDays() < 1 || c.validDays() > 36500))) throw new IllegalArgumentException("Invalid rule");
        if (c.products() == null || c.products().isEmpty() || c.products().size() > 50) throw new IllegalArgumentException("Invalid products");
        for (Product x : c.products()) { Check.required(x, "product"); Check.match(x.productId(), Check.REF, "productId"); Check.text(x.name(), 160, "name"); Check.text(x.manufacturer(), 160, "manufacturer"); }
        if (c.products().stream().map(Product::productId).distinct().count() != c.products().size() || c.products().stream().anyMatch(x -> x.productId().length() > 120)) throw new IllegalArgumentException("Invalid products");
        UUID t = p.scope().tenantId();
        var prior = db.query(RULE + "and r.rule_id=?", ruleMap(t), t, c.ruleId());
        if (!prior.isEmpty()) {
            RuleView o = prior.getFirst();
            if (o.diseaseCode().equals(c.diseaseCode()) && o.vaccineCode().equals(c.vaccineCode()) && o.dosesRequired() == c.dosesRequired() && o.validAfterDays() == c.validAfterDays() && Objects.equals(o.validDays(), c.validDays())
                && o.international() == c.international() && o.basisRef().equals(c.basisRef()) && Set.copyOf(o.products()).equals(Set.copyOf(c.products()))) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.update("insert into cert_rule(tenant_id,rule_id,disease_code,vaccine_code,doses_required,valid_after_days,valid_days,international,basis_ref,proposed_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, c.ruleId(), c.diseaseCode(), c.vaccineCode(), c.dosesRequired(), c.validAfterDays(), c.validDays(), c.international(), c.basisRef(), p.actor());
        for (Product x : c.products()) db.update("insert into cert_rule_product(tenant_id,rule_id,product_id,product_name,manufacturer) values (?,?,?,?,?)", t, c.ruleId(), x.productId(), x.name(), x.manufacturer());
        audit.record(p, "CERTIFICATE_RULE_PROPOSE", "cert_rule", c.ruleId().toString(), PURPOSE, "PROPOSED");
        return rule(t, c.ruleId());
    }

    @Transactional
    public RuleView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "CERTIFICATE_RULE_DECIDE", DECIDE);
        Check.required(id, "ruleId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        lock("cert_rule:" + t + ":" + id);
        RuleView v = rule(t, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "CERTIFICATE_RULE_DECIDE", "cert_rule", id.toString(), PURPOSE, "SELF_APPROVAL");
        db.update("insert into cert_rule_event(tenant_id,rule_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "CERTIFICATE_RULE_DECIDE", "cert_rule", id.toString(), PURPOSE, target);
        return rule(t, id);
    }
    @Transactional(readOnly = true)
    public List<RuleView> rules(Principal p) {
        gate.require(p, "CERTIFICATE_RULE_LIST", READ);
        return db.query(RULE + "order by r.created_at desc,r.rule_id limit 200", ruleMap(p.scope().tenantId()), p.scope().tenantId());
    }

    // ------------------------------------------------------------------ certificates
    private static final String CANCELLED = "(exists(select 1 from cert_cancellation x where x.tenant_id=c.tenant_id and x.certificate_id=c.certificate_id) or exists(select 1 from imm_dose_void v where v.tenant_id=c.tenant_id and v.dose_id=c.dose_id))";
    private static final String SELECT = "select c.*,r.disease_code,r.international,q.product_name,q.manufacturer,(c.created_at at time zone current_setting('TimeZone'))::date as issued_on," + CANCELLED + " as cancelled,"
        + "coalesce((select x.reason_code from cert_cancellation x where x.tenant_id=c.tenant_id and x.certificate_id=c.certificate_id),(select 'DOSE_WITHDRAWN' from imm_dose_void v where v.tenant_id=c.tenant_id and v.dose_id=c.dose_id)) as cancel_reason"
        + " from cert_certificate c join cert_rule r on r.tenant_id=c.tenant_id and r.rule_id=c.rule_id join cert_rule_product q on q.tenant_id=c.tenant_id and q.rule_id=c.rule_id and q.product_id=c.product_id where c.tenant_id=? ";
    private static final RowMapper<CertificateView> MAP = (rs, i) -> {
        LocalDate from = rs.getObject("valid_from", LocalDate.class), to = rs.getObject("valid_to", LocalDate.class);
        return new CertificateView(rs.getObject("certificate_id", UUID.class), rs.getString("number"), rs.getObject("person_id", UUID.class), rs.getObject("dose_id", UUID.class), rs.getString("disease_code"), rs.getBoolean("international"), rs.getString("holder_name"),
            rs.getObject("birth_date", LocalDate.class), rs.getString("sex"), rs.getString("nationality"), rs.getString("document_type"), rs.getString("document_number"), rs.getString("guardian_name"), rs.getString("product_name"), rs.getString("manufacturer"),
            rs.getString("batch_ref"), rs.getInt("dose_number"), rs.getObject("given_on", LocalDate.class), rs.getString("clinician_name"), rs.getString("institution_code"), rs.getString("institution_name"), from, to, rs.getObject("issued_on", LocalDate.class),
            rs.getObject("signature_ends", LocalDate.class), rs.getString("key_id"), rs.getString("fingerprint"), rs.getString("signed_text"), state(rs.getBoolean("cancelled"), from, to), rs.getString("cancel_reason"), !"LIVE".equals(rs.getString("stage")),
            rs.getString("issuer_name_en"), rs.getString("issuer_name_fr"), rs.getString("issuer_country"));
    };
    static String state(boolean cancelled, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now();
        return cancelled ? "CANCELLED" : today.isBefore(from) ? "NOT_YET_VALID" : to != null && today.isAfter(to) ? "EXPIRED" : "VALID";
    }
    private void lock(String key) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, key); }
    private CertificateView one(Principal p, UUID id) { Check.required(id, "certificateId"); return db.query(SELECT + "and c.certificate_id=?", MAP, p.scope().tenantId(), id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }

    private record Dose(UUID person, String vaccine, int number, LocalDate given, String batch, String facility, String recordedBy, boolean voided, String family, String givenName, LocalDate birth, String gender) {}

    @Transactional
    public CertificateView issue(Principal p, IssueCommand c) {
        gate.require(p, "CERTIFICATE_ISSUE", ISSUE);
        Check.required(c, "command"); Check.required(c.certificateId(), "certificateId"); Check.required(c.doseId(), "doseId"); Check.match(c.productId(), Check.REF, "productId"); Check.text(c.institutionName(), 120, "institutionName"); Check.text(c.clinicianName(), 160, "clinicianName");
        String nationality = blank(c.nationality()), type = blank(c.documentType()), number = blank(c.documentNumber()), guardian = blank(c.guardianName());
        if (nationality != null && !Set.of(Locale.getISOCountries(Locale.IsoCountryCode.PART1_ALPHA3).toArray(String[]::new)).contains(nationality)) throw new IllegalArgumentException("Invalid nationality");
        if ((type == null) != (number == null)) throw new IllegalArgumentException("Invalid documentNumber");
        if (type != null) { Check.in(type, Set.of("PASSPORT", "NATIONAL_ID", "OTHER"), "documentType"); if (!number.matches("[A-Za-z0-9 ./-]{3,40}")) throw new IllegalArgumentException("Invalid documentNumber"); }
        if (guardian != null) Check.text(guardian, 160, "guardianName");
        UUID t = p.scope().tenantId();
        if (!signer.issuesFor(t)) throw gate.reject(p, "CERTIFICATE_ISSUE", TYPE, c.certificateId().toString(), PURPOSE, "CERTIFICATES_NOT_CONFIGURED");
        lock("cert_dose:" + t + ":" + c.doseId());
        var prior = db.query(SELECT + "and c.certificate_id=?", MAP, t, c.certificateId());
        if (!prior.isEmpty()) {
            CertificateView o = prior.getFirst();
            if (o.doseId().equals(c.doseId()) && o.institutionName().equals(c.institutionName().trim()) && o.clinicianName().equals(c.clinicianName().trim()) && Objects.equals(o.nationality(), nationality) && Objects.equals(o.documentNumber(), number) && Objects.equals(o.guardianName(), guardian)) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        Dose d = db.query("select d.person_id,d.vaccine_code,d.dose_number,(d.administered_at at time zone current_setting('TimeZone'))::date,d.batch_ref,d.facility_ref,d.recorded_by,exists(select 1 from imm_dose_void v where v.tenant_id=d.tenant_id and v.dose_id=d.dose_id),"
            + "x.family_name,x.given_name,x.birth_date,x.gender from imm_dose d join imm_person x on x.tenant_id=d.tenant_id and x.person_id=d.person_id where d.tenant_id=? and d.dose_id=?",
            (rs, i) -> new Dose(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getString(7), rs.getBoolean(8), rs.getString(9), rs.getString(10), rs.getObject(11, LocalDate.class), rs.getString(12)), t, c.doseId())
            .stream().findFirst().orElseThrow(FoundationExceptions.Missing::new);
        java.util.function.Function<String, RuntimeException> no = reason -> gate.reject(p, "CERTIFICATE_ISSUE", "imm_dose", c.doseId().toString(), PURPOSE, reason);
        if (d.voided()) throw no.apply("DOSE_WITHDRAWN");
        if (d.recordedBy().equals(p.actor())) throw no.apply("SELF_ISSUE");
        if (d.batch() == null || d.batch().isBlank()) throw no.apply("BATCH_MISSING");
        RuleView r = db.query(RULE + "and r.vaccine_code=? and " + IN_FORCE, ruleMap(t), t, d.vaccine()).stream().findFirst().orElseThrow(() -> no.apply("NO_APPROVED_CERTIFICATE_RULE"));
        Product product = r.products().stream().filter(x -> x.productId().equals(c.productId())).findFirst().orElseThrow(() -> no.apply("PRODUCT_NOT_IN_RULE"));
        if (d.number() < r.dosesRequired()) throw no.apply("DOSES_INCOMPLETE");
        String institution = institution(t, d.facility()).orElseThrow(() -> no.apply("INSTITUTION_NOT_REGISTERED"));
        if (!db.queryForList("select 1 from cert_certificate c where c.tenant_id=? and c.dose_id=? and c.stage=? and not " + CANCELLED, Integer.class, t, c.doseId(), signer.stage().name()).isEmpty()) throw new FoundationExceptions.Conflict("CERTIFICATE_EXISTS");

        LocalDate from = d.given().plusDays(r.validAfterDays()), to = r.validDays() == null ? null : from.plusDays(r.validDays() - 1), today = LocalDate.now(), ends = today.plus(signer.signatureLasts());
        if (to != null && to.isBefore(today)) throw no.apply("VACCINATION_NO_LONGER_COUNTS");
        if (to != null && to.isBefore(ends)) ends = to;
        String holder = d.family().trim().toUpperCase(Locale.ROOT) + " " + d.givenName().trim();
        var vaccine = new LinkedHashMap<String, Object>();
        vaccine.put("vp", product.productId()); vaccine.put("dt", d.given().toString()); vaccine.put("cn", c.clinicianName().trim()); vaccine.put("is", institution); vaccine.put("bo", d.batch()); vaccine.put("vls", from.toString()); if (to != null) vaccine.put("vle", to.toString());
        var body = new LinkedHashMap<String, Object>();
        body.put("n", holder); body.put("dob", d.birth().toString()); body.put("s", d.gender()); if (nationality != null) body.put("ntl", nationality);
        if (number != null) { body.put("nid", number); body.put("ndt", type.equals("PASSPORT") ? "PPN" : type.equals("NATIONAL_ID") ? "NI" : "U"); }
        if (guardian != null) body.put("gn", guardian);
        body.put("v", List.of(vaccine));
        var claims = new LinkedHashMap<Object, Object>();
        ZoneId zone = ZoneId.systemDefault();
        claims.put(1, signer.signedCountry()); claims.put(6, Instant.now().getEpochSecond()); claims.put(4, ends.plusDays(1).atStartOfDay(zone).toEpochSecond()); claims.put(-260, Map.of(DEVELOPMENT_CLAIM, body));
        String text = CertificateCodec.encode(claims, signer.kid(), signer::sign), fingerprint = sha256(text);
        CertificateSigner.Issuer issuer = signer.issuer();
        db.update("insert into cert_certificate(tenant_id,certificate_id,number,person_id,dose_id,rule_id,product_id,holder_name,birth_date,sex,nationality,document_type,document_number,guardian_name,clinician_name,institution_code,institution_name,given_on,batch_ref,dose_number,"
            + "valid_from,valid_to,signed_text,fingerprint,key_id,signature_ends,issued_by,stage,issuer_name_en,issuer_name_fr,issuer_country,issuer_approval_ref) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.certificateId(), number(), d.person(), c.doseId(), r.ruleId(), product.productId(), holder, d.birth(), d.gender(), nationality, type, number, guardian, c.clinicianName().trim(), institution, c.institutionName().trim(), d.given(), d.batch(), d.number(),
            from, to, text, fingerprint, signer.keyId(), ends, p.actor(),
            signer.stage().name(), issuer == null ? null : issuer.nameEn(), issuer == null ? null : issuer.nameFr(), issuer == null ? null : issuer.country(), issuer == null ? null : issuer.approvalRef());
        audit.record(p, "CERTIFICATE_ISSUE", TYPE, c.certificateId().toString(), PURPOSE, r.diseaseCode());
        return one(p, c.certificateId());
    }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String number() { var s = new StringBuilder("VC-"); for (int i = 0; i < 8; i++) { if (i == 4) s.append('-'); s.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length()))); } return s.toString(); }
    static String sha256(String s) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); } }
    /** The official code of the open, licensed facility a dose names (by its reference or its code). */
    private Optional<String> institution(UUID t, String ref) {
        String key = ref.startsWith("facility:") ? ref.substring(9) : ref;
        return db.queryForList("select s.official_code from facility_submission s where s.tenant_id=? and (s.facility_ref::text=lower(?) or s.official_code=?) and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)"
            + " and s.licence_expiry>=current_date and " + PerformanceService.FAC_ACTIVE + " order by s.official_code limit 1", String.class, t, key, key).stream().findFirst();
    }

    @Transactional
    public CertificateView cancel(Principal p, UUID id, String reasonCode) {
        gate.require(p, "CERTIFICATE_CANCEL", ISSUE);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        CertificateView v = one(p, id);
        lock("cert_dose:" + p.scope().tenantId() + ":" + v.doseId());
        v = one(p, id);
        if (v.state().equals("CANCELLED")) return v;
        db.update("insert into cert_cancellation(tenant_id,certificate_id,reason_code,actor) values (?,?,?,?)", p.scope().tenantId(), id, reasonCode, p.actor());
        audit.record(p, "CERTIFICATE_CANCEL", TYPE, id.toString(), PURPOSE, reasonCode);
        return one(p, id);
    }
    @Transactional
    public CertificateView detail(Principal p, UUID id) { gate.require(p, "CERTIFICATE_READ", READ); CertificateView v = one(p, id); audit.record(p, "CERTIFICATE_READ", TYPE, id.toString(), PURPOSE, "READ"); return v; }
    /** For the citizen app only: the caller has already proved which people are theirs. */
    public List<CertificateView> linkedCertificates(Principal p, Collection<UUID> people) {
        List<Object> args = new ArrayList<>(List.of(p.scope().tenantId())); args.addAll(people);
        return db.query(SELECT + "and c.person_id in (" + Check.placeholders(people.size()) + ") order by c.created_at desc limit 100", MAP, args.toArray());
    }
    /** The holder blocks a lost or misused certificate. people: whose certificates the caller may block, already proved. */
    public CertificateView blockOwn(Principal p, UUID id, Collection<UUID> people, String reasonCode) {
        CertificateView v = one(p, id);
        if (!people.contains(v.personId())) throw new FoundationExceptions.Missing();
        lock("cert_dose:" + p.scope().tenantId() + ":" + v.doseId());
        v = one(p, id);
        if (v.state().equals("CANCELLED")) return v;
        db.update("insert into cert_cancellation(tenant_id,certificate_id,reason_code,actor) values (?,?,?,?)", p.scope().tenantId(), id, reasonCode, p.actor());
        return one(p, id);
    }
    /** Newest first; with a person, only theirs. */
    @Transactional(readOnly = true)
    public Keyset.Page<CertificateView> page(Principal p, UUID person, String cursor, Integer limit) {
        gate.require(p, "CERTIFICATE_LIST", READ);
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "and (?::uuid is null or c.person_id=?::uuid) and " + Keyset.seek("c.created_at", "c.certificate_id") + Keyset.order("c.created_at", "c.certificate_id") + "limit ?",
            Keyset.keyed(MAP, "created_at", "certificate_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId(), person, person)), size);
    }

    // ------------------------------------------------------------------ public, no sign-in
    private UUID bindIssuer() { UUID t = signer.tenant(); DatabaseScope.bind(db, new Scope(t, t, "public-certificate-check")); return t; }
    @Transactional(readOnly = true)
    public Trust trust() {
        if (!signer.configured()) return new Trust(false, true, Instant.now(), List.of(), List.of(), List.of(), List.of());
        UUID t = bindIssuer();
        var cancelled = db.queryForList("select substr(c.fingerprint,1,32) from cert_certificate c where c.tenant_id=? and c.signature_ends>=current_date and " + CANCELLED + " order by 1", String.class, t);
        var institutions = db.query("select distinct on (institution_code) institution_code,institution_name from cert_certificate where tenant_id=? order by institution_code,created_at desc", (rs, i) -> new Institution(rs.getString(1), rs.getString(2)), t);
        var products = db.query("select distinct on (q.product_id) q.product_id,r.disease_code||'|'||q.product_name,q.manufacturer from cert_rule_product q join cert_rule r on r.tenant_id=q.tenant_id and r.rule_id=q.rule_id join cert_rule_event e on e.tenant_id=q.tenant_id and e.rule_id=q.rule_id and e.state='APPROVED' where q.tenant_id=? order by q.product_id,e.seq desc",
            (rs, i) -> new Product(rs.getString(1), rs.getString(2), rs.getString(3)), t);
        var issuer = signer.issuer(); var keys = new ArrayList<Key>();
        keys.add(new Key(signer.keyId(), signer.publicKey(), !signer.live(), issuer == null ? null : issuer.nameEn(), issuer == null ? null : issuer.nameFr()));
        for (var k : signer.earlier()) { // a key nobody signed live certificates with here stays a test key
            var names = db.query("select issuer_name_en,issuer_name_fr from cert_certificate where tenant_id=? and key_id=? and stage='LIVE' order by created_at desc limit 1", (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, t, k.keyId()).stream().findFirst();
            keys.add(new Key(k.keyId(), k.publicKey(), names.isEmpty(), names.map(n -> n[0]).orElse(null), names.map(n -> n[1]).orElse(null)));
        }
        return new Trust(true, !signer.live(), Instant.now(), keys, cancelled, institutions, products);
    }
    /** What a number alone may tell anyone: the state, whether it is a test, and nothing about the holder. */
    @Transactional(readOnly = true)
    public NumberState numberState(String number) {
        var unknown = new NumberState("UNKNOWN", null);
        if (number == null || !number.toUpperCase(Locale.ROOT).matches("VC-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}") || !signer.configured()) return unknown;
        return db.query("select " + CANCELLED + ",c.valid_from,c.valid_to,c.stage from cert_certificate c where c.tenant_id=? and c.number=?", (rs, i) -> new NumberState(state(rs.getBoolean(1), rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class)),
            signer.live() ? (Boolean) !"LIVE".equals(rs.getString(4)) : null), bindIssuer(), number.toUpperCase(Locale.ROOT)).stream().findFirst().orElse(unknown);
    }
    @Transactional(readOnly = true)
    public String status(String number) { return numberState(number).state(); }
}
