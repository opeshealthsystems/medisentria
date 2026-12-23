package com.opeshealth.medisentria.foundation.terminology;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-09 terminology and institutional data. Import a licensed version, validate code-system identifiers and mappings,
 * review impact, publish with a rollback pointer. Releases are immutable, so history is always retained.
 * The content digest is an integrity attestation only. When a signing mode is configured (docs/release/code-set-signing.md), a release is in use only with a signature by the configured key.
 * Mappings are never inferred: every mapping must carry source evidence.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class TerminologyService {
    public static final Gate.Requirement STEWARD = Gate.Requirement.of(Set.of("terminology_steward"), Set.of("terminology_management"), false);
    public static final Gate.Requirement PUBLISHER = Gate.Requirement.of(Set.of("clinical_reviewer"), Set.of("terminology_management"), true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("terminology_steward", "clinical_reviewer", "registry_steward", "government_reviewer"),
        Set.of("terminology_management", "registry_management"), false);

    public record Concept(String code, String display, String language) {}
    public record Mapping(String fromCode, String toSystem, String toCode, String evidenceRef) {}
    public record ImportCommand(UUID releaseId, String systemUri, String version, String edition, String sourceLicence, List<Concept> concepts, List<Mapping> mappings) {}
    public record ReleaseView(UUID releaseId, String systemUri, String version, String edition, String sourceLicence, String contentSha256,
                              int conceptCount, int mappingCount, String status, String importedBy, String integrity) {}
    public enum SignatureResult { VALID, NOT_SIGNED, INVALID, CONTENT_CHANGED, EARLIER_KEY }
    /** mode: OFF, PLATFORM or EXTERNAL. result is null until someone asks for a check. signature: DER in base64. The other fields are null without a signature. */
    public record SignatureView(UUID releaseId, CodeSetSigner.Mode mode, String trustedKeyId, String keyId, String custody, String signature, String publicKey, String signedBy, java.time.Instant signedAt, SignatureResult result) {}
    public record Impact(UUID releaseId, UUID activeReleaseId, List<String> added, List<String> removed, List<String> displayChanged, List<String> unmappedCodes) {}
    public record Pointer(long seq, String action, UUID releaseId, UUID previousReleaseId, String approvalRef, String actor, java.time.Instant occurredAt) {}
    public static final Set<String> STATUSES = Set.of("ACTIVE", "SUPERSEDED", "IMPORTED");
    /** Governed export of release impact: steward or reviewer with fresh step-up. */
    public static final Gate.Requirement EXPORT = Gate.Requirement.of(Set.of("terminology_steward", "clinical_reviewer"), Set.of("terminology_management"), true);
    public record ConceptView(String systemUri, String version, String code, String display, String language, UUID releaseId) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final CodeSetSigner signer;
    public TerminologyService(JdbcTemplate db, Gate gate, AuditService audit, CodeSetSigner signer) { this.db = db; this.gate = gate; this.audit = audit; this.signer = signer; }

    @Transactional
    public ReleaseView importRelease(Principal p, ImportCommand c) {
        gate.require(p, "TERMINOLOGY_IMPORT", STEWARD);
        Check.required(c, "command"); Check.required(c.releaseId(), "releaseId");
        String res = c.releaseId().toString();
        Check.text(c.version(), 80, "version"); Check.text(c.sourceLicence(), 200, "sourceLicence");
        if (c.concepts() == null || c.concepts().isEmpty() || c.concepts().size() > 20000) throw new IllegalArgumentException("Invalid concepts");
        List<Mapping> mappings = c.mappings() == null ? List.of() : c.mappings();
        if (mappings.size() > 20000) throw new IllegalArgumentException("Invalid mappings");
        if (!CodeSystems.known(c.systemUri())) throw gate.reject(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", "MISSING_OR_UNKNOWN_CODE_SYSTEM");
        Set<String> seen = new HashSet<>();
        for (Concept k : c.concepts()) {
            Check.required(k, "concept"); Check.text(k.display(), 500, "display"); Check.in(k.language(), Set.of("en", "fr"), "language");
            String problem = CodeSystems.problem(c.systemUri(), c.edition(), k.code());
            if (problem != null) throw gate.reject(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", problem);
            if (!seen.add(k.code() + "|" + k.language())) throw gate.reject(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", "DUPLICATE_CONCEPT");
        }
        Set<String> codes = new HashSet<>();
        c.concepts().forEach(k -> codes.add(k.code()));
        for (Mapping m : mappings) {
            Check.required(m, "mapping");
            if (!codes.contains(m.fromCode()) || !CodeSystems.known(m.toSystem())) throw gate.reject(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", "INVALID_MAPPING");
            if (m.evidenceRef() == null || !Check.REF.matcher(m.evidenceRef()).matches()) throw gate.reject(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", "MAPPING_EVIDENCE_REQUIRED");
            if (m.toCode() == null || !CodeSystems.PATTERNS.get(m.toSystem()).matcher(m.toCode()).matches()) throw gate.reject(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", "INVALID_MAPPING");
        }
        String digest = digest(c);
        var byId = db.query("select content_sha256 from terminology_release where tenant_id=? and release_id=?", (rs, i) -> rs.getString(1), p.scope().tenantId(), c.releaseId());
        if (!byId.isEmpty()) {
            if (byId.getFirst().equals(digest)) return release(p.scope(), c.releaseId());
            throw new FoundationExceptions.Conflict("RELEASE_ID_REUSED");
        }
        var byVersion = db.query("select content_sha256 from terminology_release where tenant_id=? and system_uri=? and version=?", (rs, i) -> rs.getString(1), p.scope().tenantId(), c.systemUri(), c.version());
        if (!byVersion.isEmpty()) throw new FoundationExceptions.Conflict("VERSION_ALREADY_IMPORTED");
        db.update("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.releaseId(), c.systemUri(), c.version(), c.edition(), c.sourceLicence(), digest, p.actor());
        db.batchUpdate("insert into terminology_code(tenant_id,release_id,code,language,display) values (?,?,?,?,?)",
            c.concepts().stream().map(k -> new Object[]{p.scope().tenantId(), c.releaseId(), k.code(), k.language(), k.display().trim()}).toList());
        if (!mappings.isEmpty()) db.batchUpdate("insert into terminology_mapping(tenant_id,release_id,from_code,to_system,to_code,evidence_ref) values (?,?,?,?,?,?)",
            mappings.stream().map(m -> new Object[]{p.scope().tenantId(), c.releaseId(), m.fromCode(), m.toSystem(), m.toCode(), m.evidenceRef()}).toList());
        audit.record(p, "TERMINOLOGY_IMPORT", "terminology_release", res, "terminology_management", "IMPORTED", c.version());
        return release(p.scope(), c.releaseId());
    }

    /** Review the impact of a release against the one currently active for the same system. */
    @Transactional(readOnly = true)
    public Impact impact(Principal p, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_IMPACT", READ);
        ReleaseView r = release(p.scope(), releaseId);
        UUID active = activeRelease(p.scope(), r.systemUri());
        Map<String, String> now = display(p.scope(), releaseId);
        Map<String, String> before = active == null ? Map.of() : display(p.scope(), active);
        List<String> added = new ArrayList<>(), removed = new ArrayList<>(), changed = new ArrayList<>();
        now.forEach((k, v) -> { if (!before.containsKey(k)) added.add(k); else if (!before.get(k).equals(v)) changed.add(k); });
        before.keySet().forEach(k -> { if (!now.containsKey(k)) removed.add(k); });
        var unmapped = db.queryForList("select distinct c.code from terminology_code c where c.tenant_id=? and c.release_id=? and not exists(select 1 from terminology_mapping m where m.tenant_id=c.tenant_id and m.release_id=c.release_id and m.from_code=c.code) order by c.code",
            String.class, p.scope().tenantId(), releaseId);
        Collections.sort(added); Collections.sort(removed); Collections.sort(changed);
        return new Impact(releaseId, active, added, removed, changed, unmapped);
    }

    @Transactional
    public ReleaseView publish(Principal p, UUID releaseId, String approvalRef) {
        gate.require(p, "TERMINOLOGY_PUBLISH", PUBLISHER);
        Check.match(approvalRef, Check.REF, "approvalRef");
        ReleaseView r = release(p.scope(), releaseId);
        UUID active = activeRelease(p.scope(), r.systemUri());
        if (releaseId.equals(active)) return r;
        if (r.importedBy().equals(p.actor())) throw gate.reject(p, "TERMINOLOGY_PUBLISH", "terminology_release", releaseId.toString(), "terminology_management", "SELF_APPROVAL");
        requireSignature(p, "TERMINOLOGY_PUBLISH", r);
        db.update("insert into terminology_active(tenant_id,system_uri,release_id,action,previous_release_id,approval_ref,content_sha256,actor) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), r.systemUri(), releaseId, "PUBLISH", active, approvalRef, r.contentSha256(), p.actor());
        audit.record(p, "TERMINOLOGY_PUBLISH", "terminology_release", releaseId.toString(), "terminology_management", "PUBLISHED", r.version());
        return release(p.scope(), releaseId);
    }

    /** Re-activate the release that was active before the current one. Nothing is deleted. */
    @Transactional
    public ReleaseView rollback(Principal p, String systemUri, String approvalRef) {
        gate.require(p, "TERMINOLOGY_ROLLBACK", PUBLISHER);
        Check.match(approvalRef, Check.REF, "approvalRef");
        if (!CodeSystems.known(systemUri)) throw gate.reject(p, "TERMINOLOGY_ROLLBACK", "terminology_release", String.valueOf(systemUri), "terminology_management", "MISSING_OR_UNKNOWN_CODE_SYSTEM");
        var head = db.query("select release_id,previous_release_id,content_sha256 from terminology_active where tenant_id=? and system_uri=? order by seq desc limit 1",
            (rs, i) -> new UUID[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, p.scope().tenantId(), systemUri);
        if (head.isEmpty() || head.getFirst()[1] == null) throw gate.reject(p, "TERMINOLOGY_ROLLBACK", "terminology_release", systemUri, "terminology_management", "NO_ROLLBACK_TARGET");
        UUID target = head.getFirst()[1];
        ReleaseView t = release(p.scope(), target);
        requireSignature(p, "TERMINOLOGY_ROLLBACK", t);
        db.update("insert into terminology_active(tenant_id,system_uri,release_id,action,previous_release_id,approval_ref,content_sha256,actor) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), systemUri, target, "ROLLBACK", head.getFirst()[0], approvalRef, t.contentSha256(), p.actor());
        audit.record(p, "TERMINOLOGY_ROLLBACK", "terminology_release", target.toString(), "terminology_management", "ROLLED_BACK", t.version());
        return release(p.scope(), target);
    }

    // ------------------------------------------------------------------ signatures
    private record Stored(String keyId, String custody, String publicKey, String contentSha256, String signature, String signedBy, java.time.Instant signedAt) {}
    /** The signature by the configured key if there is one, otherwise the newest by an earlier key. */
    private Optional<Stored> stored(UUID tenant, UUID releaseId) {
        String current = signer.key() == null ? "" : signer.key().keyId();
        return db.query("select key_id,custody,public_key,content_sha256,signature,signed_by,signed_at from terminology_release_signature where tenant_id=? and release_id=? order by (key_id=?) desc,signed_at desc limit 1",
            (rs, i) -> new Stored(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, java.time.OffsetDateTime.class).toInstant()), tenant, releaseId, current).stream().findFirst();
    }
    /** Reads every code and mapping again, so a row changed behind the application's back is found. */
    private boolean contentChanged(UUID tenant, ReleaseView r) {
        List<String> lines = new ArrayList<>(List.of(r.systemUri() + "|" + r.version() + "|" + r.edition()));
        lines.addAll(db.query("select code,language,display from terminology_code where tenant_id=? and release_id=?", (rs, i) -> "C|" + rs.getString(1) + "|" + rs.getString(2) + "|" + rs.getString(3), tenant, r.releaseId()));
        lines.addAll(db.query("select from_code,to_system,to_code,evidence_ref from terminology_mapping where tenant_id=? and release_id=?", (rs, i) -> "M|" + rs.getString(1) + "|" + rs.getString(2) + "|" + rs.getString(3) + "|" + rs.getString(4), tenant, r.releaseId()));
        return !digest(lines).equals(r.contentSha256());
    }
    private SignatureResult verify(UUID tenant, ReleaseView r) {
        var s = stored(tenant, r.releaseId());
        if (s.isEmpty()) return SignatureResult.NOT_SIGNED;
        if (!s.get().contentSha256().equals(r.contentSha256()) || contentChanged(tenant, r)) return SignatureResult.CONTENT_CHANGED;
        boolean trusted = signer.key() != null && signer.key().keyId().equals(s.get().keyId());
        SigningKey key = trusted ? signer.key() : SigningKey.stored(s.get().publicKey());
        if (!key.verifies(CodeSetSigner.statement(tenant, r), Base64.getDecoder().decode(s.get().signature()))) return SignatureResult.INVALID;
        return trusted ? SignatureResult.VALID : SignatureResult.EARLIER_KEY;
    }
    private void store(Principal p, ReleaseView r, byte[] der) {
        db.update("insert into terminology_release_signature(tenant_id,release_id,key_id,custody,public_key,content_sha256,signature,signed_by) values (?,?,?,?,?,?,?,?) on conflict do nothing",
            p.scope().tenantId(), r.releaseId(), signer.key().keyId(), signer.mode().name(), signer.key().publicKey(), r.contentSha256(), Base64.getEncoder().encodeToString(der), p.actor());
        audit.record(p, "TERMINOLOGY_SIGN", "terminology_release", r.releaseId().toString(), "terminology_management", signer.mode().name(), signer.key().keyId());
    }
    /** Before a release comes into use: nothing when signing is off; signed here in platform mode; refused in external mode until a valid signature was uploaded. */
    private void requireSignature(Principal p, String action, ReleaseView r) {
        if (signer.mode() == CodeSetSigner.Mode.OFF) return;
        UUID tenant = p.scope().tenantId(); String res = r.releaseId().toString();
        SignatureResult now = verify(tenant, r);
        if (now == SignatureResult.VALID) return;
        if (now == SignatureResult.CONTENT_CHANGED || contentChanged(tenant, r)) throw gate.reject(p, action, "terminology_release", res, "terminology_management", "CONTENT_CHANGED");
        if (now == SignatureResult.INVALID) throw gate.reject(p, action, "terminology_release", res, "terminology_management", "SIGNATURE_INVALID");
        if (signer.mode() == CodeSetSigner.Mode.EXTERNAL) throw gate.reject(p, action, "terminology_release", res, "terminology_management", "SIGNATURE_REQUIRED");
        store(p, r, SigningKey.der(signer.key().sign(CodeSetSigner.statement(tenant, r))));
    }
    private SignatureView view(UUID tenant, UUID releaseId, SignatureResult result) {
        String trusted = signer.key() == null ? null : signer.key().keyId();
        return stored(tenant, releaseId).map(s -> new SignatureView(releaseId, signer.mode(), trusted, s.keyId(), s.custody(), s.signature(), s.publicKey(), s.signedBy(), s.signedAt(), result))
            .orElseGet(() -> new SignatureView(releaseId, signer.mode(), trusted, null, null, null, null, null, null, result));
    }
    @Transactional(readOnly = true)
    public SignatureView signature(Principal p, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_LIST", READ);
        return view(p.scope().tenantId(), release(p.scope(), releaseId).releaseId(), null);
    }
    /** Checks the signature and the content behind it now, and records the answer. */
    @Transactional
    public SignatureView verifySignature(Principal p, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_SIGNATURE_VERIFY", READ);
        SignatureResult result = verify(p.scope().tenantId(), release(p.scope(), releaseId));
        audit.record(p, "TERMINOLOGY_SIGNATURE_VERIFY", "terminology_release", releaseId.toString(), "terminology_management", result.name());
        return view(p.scope().tenantId(), releaseId, result);
    }
    /** The file to sign, or to check a signature against with other software. */
    @Transactional
    public byte[] statement(Principal p, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_STATEMENT", READ);
        ReleaseView r = release(p.scope(), releaseId);
        if (contentChanged(p.scope().tenantId(), r)) throw gate.reject(p, "TERMINOLOGY_STATEMENT", "terminology_release", releaseId.toString(), "terminology_management", "CONTENT_CHANGED");
        audit.record(p, "TERMINOLOGY_STATEMENT", "terminology_release", releaseId.toString(), "terminology_management", "DOWNLOADED");
        return CodeSetSigner.statement(p.scope().tenantId(), r);
    }
    /**
     * External mode: stores a signature made elsewhere, if it matches the configured public key. Platform mode, without a signature: signs a release published before signing was switched on
     * or before the key was changed.
     */
    @Transactional
    public SignatureView sign(Principal p, UUID releaseId, String signature) {
        gate.require(p, "TERMINOLOGY_SIGN", PUBLISHER);
        ReleaseView r = release(p.scope(), releaseId);
        UUID tenant = p.scope().tenantId(); String res = releaseId.toString();
        if (signer.mode() == CodeSetSigner.Mode.OFF) throw gate.reject(p, "TERMINOLOGY_SIGN", "terminology_release", res, "terminology_management", "SIGNING_NOT_SET_UP");
        if (r.importedBy().equals(p.actor())) throw gate.reject(p, "TERMINOLOGY_SIGN", "terminology_release", res, "terminology_management", "SELF_APPROVAL");
        if (signer.mode() == CodeSetSigner.Mode.PLATFORM) {
            if (signature != null) throw gate.reject(p, "TERMINOLOGY_SIGN", "terminology_release", res, "terminology_management", "SIGNED_BY_THE_PLATFORM");
            if (r.status().equals("IMPORTED")) throw gate.reject(p, "TERMINOLOGY_SIGN", "terminology_release", res, "terminology_management", "PUBLISH_BEFORE_SIGNING");
            requireSignature(p, "TERMINOLOGY_SIGN", r);
        } else {
            byte[] given;
            try { given = Base64.getDecoder().decode(signature == null || signature.length() > 200 ? "" : signature.trim()); } catch (IllegalArgumentException ex) { given = new byte[0]; }
            if (contentChanged(tenant, r)) throw gate.reject(p, "TERMINOLOGY_SIGN", "terminology_release", res, "terminology_management", "CONTENT_CHANGED");
            if (given.length == 0 || !signer.key().verifies(CodeSetSigner.statement(tenant, r), given)) throw gate.reject(p, "TERMINOLOGY_SIGN", "terminology_release", res, "terminology_management", "SIGNATURE_INVALID");
            if (verify(tenant, r) != SignatureResult.VALID) store(p, r, given.length == 64 ? SigningKey.der(given) : given);
        }
        return view(tenant, releaseId, verify(tenant, r));
    }

    /** Resolve a code in the release active for the system (or in a named historic release). */
    @Transactional(readOnly = true)
    public List<ConceptView> lookup(Principal p, String systemUri, String code, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_LOOKUP", READ);
        Check.match(code, Check.CODE, "code");
        UUID use = releaseId != null ? releaseId : activeRelease(p.scope(), systemUri);
        if (use == null) return List.of();
        ReleaseView r = release(p.scope(), use);
        if (!r.systemUri().equals(systemUri)) throw new FoundationExceptions.Missing();
        return db.query("select code,display,language from terminology_code where tenant_id=? and release_id=? and code=? order by language",
            (rs, i) -> new ConceptView(systemUri, r.version(), rs.getString(1), rs.getString(2), rs.getString(3), use), p.scope().tenantId(), use, code);
    }

    @Transactional(readOnly = true)
    public List<ReleaseView> releases(Principal p) { return releases(p, null, null); }

    /** One release by id, for the release page (no client-side search of the full list). */
    @Transactional(readOnly = true)
    public ReleaseView releaseById(Principal p, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_LIST", READ);
        return release(p.scope(), releaseId);
    }

    public static final int CONCEPTS_PAGE = 100;
    /** The codes held in one release (active or not), so a reviewer sees what they publish. Ordered by code; search matches code or wording; pages are 0-based. */
    @Transactional(readOnly = true)
    public List<ConceptView> concepts(Principal p, UUID releaseId, String search, int page) {
        gate.require(p, "TERMINOLOGY_LOOKUP", READ);
        ReleaseView r = release(p.scope(), releaseId);
        String q = search == null || search.isBlank() ? "" : Check.text(search, 100, "search").toLowerCase(Locale.ROOT);
        return db.query("select code,display,language from terminology_code where tenant_id=? and release_id=? and (position(? in lower(code))>0 or position(? in lower(display))>0) order by code,language limit ? offset ?",
            (rs, i) -> new ConceptView(r.systemUri(), r.version(), rs.getString(1), rs.getString(2), rs.getString(3), releaseId), p.scope().tenantId(), releaseId, q, q, CONCEPTS_PAGE, Check.page(page) * (long) CONCEPTS_PAGE);
    }

    /** CORE-09-P01: register filtered by code system and status. */
    @Transactional(readOnly = true)
    public List<ReleaseView> releases(Principal p, String systemUri, String status) { return Keyset.all((c, n) -> releasesPage(p, systemUri, status, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ReleaseView> releasesPage(Principal p, String systemUri, String status, String cursor, Integer limit) { return releasesPage(p, systemUri, new ListFilter(null, null, status, null), cursor, limit); }

    /** The period is the day of import; the search reads version, edition and licence. */
    @Transactional(readOnly = true)
    public Keyset.Page<ReleaseView> releasesPage(Principal p, String systemUri, ListFilter filter, String cursor, Integer limit) {
        String st = filter.status() == null ? null : Check.in(filter.status(), STATUSES, "status"), q = filter.search();
        String sys = systemUri == null || systemUri.isBlank() ? null : systemUri;
        if (sys != null && !CodeSystems.known(sys)) throw new IllegalArgumentException("Unknown code system");
        gate.require(p, "TERMINOLOGY_LIST", READ);
        // System and computed status are filtered in SQL before the page cut, so older matching releases are never cut off.
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var rows = db.query("select x.release_id, x.imported_at from (select r.release_id, r.system_uri, r.imported_at, lower(r.version||' '||coalesce(r.edition,'')||' '||r.source_licence) as wording,"
            + " case when r.release_id=(select a.release_id from terminology_active a where a.tenant_id=r.tenant_id and a.system_uri=r.system_uri order by a.seq desc limit 1) then 'ACTIVE'"
            + " when exists(select 1 from terminology_active a where a.tenant_id=r.tenant_id and a.release_id=r.release_id) then 'SUPERSEDED' else 'IMPORTED' end as status"
            + " from terminology_release r where r.tenant_id=?) x where (?::text is null or x.system_uri=?) and (?::text is null or x.status=?) and (?::text is null or position(? in x.wording)>0)" + ListFilter.period("x.imported_at") + "and " + Keyset.seek("x.imported_at", "x.release_id") + Keyset.order("x.imported_at", "x.release_id") + "limit ?",
            Keyset.keyed((rs, i) -> rs.getObject("release_id", UUID.class), "imported_at", "release_id"), Keyset.binds(after, size, java.util.stream.Stream.concat(java.util.stream.Stream.of(p.scope().tenantId(), sys, sys, st, st, q, q), Arrays.stream(filter.periodBinds())).toArray()));
        var pg = Keyset.page(rows, size);
        return new Keyset.Page<>(pg.items().stream().map(id -> release(p.scope(), id)).toList(), pg.nextCursor());
    }

    /** CORE-09-P02: every publish/rollback pointer for a code system, oldest first, with approval and previous release. */
    @Transactional(readOnly = true)
    public List<Pointer> history(Principal p, String systemUri) {
        gate.require(p, "TERMINOLOGY_HISTORY", READ);
        if (!CodeSystems.known(systemUri)) throw new IllegalArgumentException("Unknown code system");
        return db.query("select seq,action,release_id,previous_release_id,approval_ref,actor,occurred_at from terminology_active where tenant_id=? and system_uri=? order by seq",
            (rs, i) -> new Pointer(rs.getLong(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6),
                rs.getObject(7, java.time.OffsetDateTime.class).toInstant()), p.scope().tenantId(), systemUri);
    }

    /** CORE-09-P03: governed CSV of a release's impact (added, removed, display changes, unmapped codes). Step-up; audited with row count. */
    @Transactional
    public String exportImpactCsv(Principal p, UUID releaseId) {
        gate.require(p, "TERMINOLOGY_EXPORT", EXPORT);
        Impact i = impact(p, releaseId);
        StringBuilder out = new StringBuilder("change,code_and_language\n");
        int n = 0;
        for (var e : List.of(Map.entry("ADDED", i.added()), Map.entry("REMOVED", i.removed()), Map.entry("DISPLAY_CHANGED", i.displayChanged()), Map.entry("UNMAPPED", i.unmappedCodes()))) {
            for (String code : e.getValue()) { out.append(e.getKey()).append(',').append(com.opeshealth.medisentria.foundation.facility.FacilityService.csv(code)).append('\n'); n++; }
        }
        audit.record(p, "TERMINOLOGY_EXPORT", "terminology_release", releaseId.toString(), "terminology_management", "EXPORTED_" + n);
        return out.toString();
    }

    private UUID activeRelease(Scope scope, String systemUri) {
        var rows = db.query("select release_id from terminology_active where tenant_id=? and system_uri=? order by seq desc limit 1", (rs, i) -> rs.getObject(1, UUID.class), scope.tenantId(), systemUri);
        return rows.isEmpty() ? null : rows.getFirst();
    }
    private Map<String, String> display(Scope scope, UUID releaseId) {
        Map<String, String> out = new TreeMap<>();
        db.query("select code,language,display from terminology_code where tenant_id=? and release_id=?",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(rs.getString(1) + "|" + rs.getString(2), rs.getString(3)), scope.tenantId(), releaseId);
        return out;
    }
    private ReleaseView release(Scope scope, UUID id) {
        DatabaseScope.bind(db, scope);
        var rows = db.query("select r.release_id,r.system_uri,r.version,r.edition,r.source_licence,r.content_sha256,r.imported_by,"
            + "(select count(*) from terminology_code c where c.tenant_id=r.tenant_id and c.release_id=r.release_id),"
            + "(select count(*) from terminology_mapping m where m.tenant_id=r.tenant_id and m.release_id=r.release_id),"
            + "(select a.release_id from terminology_active a where a.tenant_id=r.tenant_id and a.system_uri=r.system_uri order by a.seq desc limit 1),"
            + "exists(select 1 from terminology_active a where a.tenant_id=r.tenant_id and a.release_id=r.release_id),"
            + "exists(select 1 from terminology_release_signature s where s.tenant_id=r.tenant_id and s.release_id=r.release_id)"
            + " from terminology_release r where r.tenant_id=? and r.release_id=?",
            (rs, i) -> {
                UUID active = rs.getObject(10, UUID.class);
                String status = id.equals(active) ? "ACTIVE" : rs.getBoolean(11) ? "SUPERSEDED" : "IMPORTED";
                return new ReleaseView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                    rs.getInt(8), rs.getInt(9), status, rs.getString(7), rs.getBoolean(12) ? "SIGNED_ES256" : "DIGEST_ONLY_NO_ASYMMETRIC_SIGNATURE");
            }, scope.tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    static String digest(ImportCommand c) {
        List<String> lines = new ArrayList<>();
        lines.add(c.systemUri() + "|" + c.version() + "|" + c.edition());
        c.concepts().forEach(k -> lines.add("C|" + k.code() + "|" + k.language() + "|" + k.display().trim()));
        if (c.mappings() != null) c.mappings().forEach(m -> lines.add("M|" + m.fromCode() + "|" + m.toSystem() + "|" + m.toCode() + "|" + m.evidenceRef()));
        return digest(lines);
    }
    private static String digest(List<String> lines) {
        Collections.sort(lines);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(String.join("\n", lines).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
