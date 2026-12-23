package com.opeshealth.medisentria.documents;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-14 document management. Invariants: uploads land in quarantine and are readable only after a clean scan; content must match an allowed type and is never
 * an executable; there is no public or signed URL, only authenticated, audited reads; a legal hold prevails over retention; disposal needs expired retention and
 * no hold. Gaps (traceability): the scanner is a labelled test; physical purge of disposed content is a privileged job not built here.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class DocumentService {
    static final Set<String> PURPOSE = Set.of("document_management");
    public static final Gate.Requirement UPLOAD = Gate.Requirement.of(Set.of("document_officer"), PURPOSE, false);
    public static final Gate.Requirement PRIVACY = Gate.Requirement.of(Set.of("privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement DISPOSE = Gate.Requirement.of(Set.of("privacy_officer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("document_officer", "privacy_officer"), PURPOSE, false);
    static final Set<String> TYPES = Set.of("application/pdf", "image/png", "image/jpeg", "text/plain");

    public record DocumentView(UUID docId, String ownerRef, String subjectRef, String classification, String contentType, LocalDate retentionUntil, String state, boolean legalHold, int latestVersion, String sha256, int sizeBytes, Instant createdAt) {}
    public record Content(UUID docId, int version, String contentType, String sha256, byte[] bytes) {}
    public record Report(Map<String, Long> byState, long quarantined, long infected, long heldPastRetention, long retentionExpiredNotDisposed) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final DocumentScanner scanner;
    public DocumentService(JdbcTemplate db, Gate gate, AuditService audit, DocumentScanner scanner) { this.db = db; this.gate = gate; this.audit = audit; this.scanner = scanner; }

    static String sha256(byte[] b) { try { StringBuilder s = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x)); return s.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }

    private DocumentView view(Principal p, UUID id) {
        var r = db.query("select d.owner_ref,d.subject_ref,d.classification,d.content_type,d.retention_until,d.created_at,"
            + "(select max(v.version) from doc_version v where v.tenant_id=d.tenant_id and v.doc_id=d.doc_id) as lv,"
            + "(select v.sha256 from doc_version v where v.tenant_id=d.tenant_id and v.doc_id=d.doc_id order by v.version desc limit 1) as h,"
            + "(select v.size_bytes from doc_version v where v.tenant_id=d.tenant_id and v.doc_id=d.doc_id order by v.version desc limit 1) as sz,"
            + "coalesce((select e.state from doc_event e where e.tenant_id=d.tenant_id and e.doc_id=d.doc_id and e.state in ('CLEAN','INFECTED','DISPOSED') order by e.seq desc limit 1),'QUARANTINED') as st,"
            + "coalesce((select e.state='HOLD_PLACED' from doc_event e where e.tenant_id=d.tenant_id and e.doc_id=d.doc_id and e.state in ('HOLD_PLACED','HOLD_RELEASED') order by e.seq desc limit 1),false) as hold "
            + "from doc_document d where d.tenant_id=? and d.doc_id=?",
            (rs, i) -> new DocumentView(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), rs.getString("st"), rs.getBoolean("hold"), rs.getInt("lv"), rs.getString("h"), rs.getInt("sz"), rs.getTimestamp(6).toInstant()), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Uploads into quarantine. A second upload with the same id and same content is a replay; the same id with different content is refused. */
    @Transactional
    public DocumentView upload(Principal p, UUID docId, String subjectRef, String classification, String contentType, LocalDate retentionUntil, byte[] content) {
        gate.require(p, "DOCUMENT_UPLOAD", UPLOAD);
        Check.required(docId, "docId"); Check.match(subjectRef, Check.REF, "subjectRef"); Check.in(classification, Set.of("INTERNAL", "RESTRICTED", "CONFIDENTIAL"), "classification"); Check.in(contentType, TYPES, "contentType"); Check.required(retentionUntil, "retentionUntil");
        if (!retentionUntil.isAfter(LocalDate.now()) || retentionUntil.isAfter(LocalDate.now().plusYears(30))) throw new IllegalArgumentException("Invalid retentionUntil");
        String hash = content == null ? "" : sha256(content);
        var prior = db.query("select (select v.sha256 from doc_version v where v.tenant_id=d.tenant_id and v.doc_id=d.doc_id and v.version=1),d.subject_ref from doc_document d where d.tenant_id=? and d.doc_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), docId);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(hash) && prior.getFirst()[1].equals(subjectRef)) return view(p, docId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String problem = DocumentRules.check(contentType, content);
        if (problem != null) throw gate.reject(p, "DOCUMENT_UPLOAD", "doc_document", docId.toString(), "document_management", problem);
        db.update("insert into doc_document(tenant_id,doc_id,owner_ref,subject_ref,classification,content_type,retention_until,created_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), docId, p.actor(), subjectRef, classification, contentType, java.sql.Date.valueOf(retentionUntil), p.actor());
        db.update("insert into doc_version(tenant_id,doc_id,version,content,sha256,size_bytes,uploaded_by) values (?,?,1,?,?,?,?)", p.scope().tenantId(), docId, content, hash, content.length, p.actor());
        audit.record(p, "DOCUMENT_UPLOAD", "doc_document", docId.toString(), "document_management", "QUARANTINED");
        return view(p, docId);
    }

    /** Runs the scanner. The document stays unreadable until it is CLEAN. */
    @Transactional
    public DocumentView scan(Principal p, UUID docId) {
        gate.require(p, "DOCUMENT_SCAN", UPLOAD);
        DocumentView d = view(p, docId);
        if (!d.state().equals("QUARANTINED")) return d;
        byte[] content = db.queryForObject("select content from doc_version where tenant_id=? and doc_id=? and version=?", byte[].class, p.scope().tenantId(), docId, d.latestVersion());
        String state = scanner.infected(content) ? "INFECTED" : "CLEAN";
        db.update("insert into doc_event(tenant_id,doc_id,version,state,actor) values (?,?,?,?,?)", p.scope().tenantId(), docId, d.latestVersion(), state, p.actor());
        audit.record(p, "DOCUMENT_SCAN", "doc_document", docId.toString(), "document_management", state);
        return view(p, docId);
    }

    /** The only way to read content: authenticated, audited, and only when clean, not disposed. */
    @Transactional
    public Content read(Principal p, UUID docId) {
        gate.require(p, "DOCUMENT_READ_CONTENT", READ);
        DocumentView d = view(p, docId);
        if (!d.state().equals("CLEAN")) throw gate.reject(p, "DOCUMENT_READ_CONTENT", "doc_document", docId.toString(), "document_management", d.state().equals("DISPOSED") ? "DOCUMENT_DISPOSED" : "NOT_SCANNED_CLEAN");
        byte[] bytes = db.queryForObject("select content from doc_version where tenant_id=? and doc_id=? and version=?", byte[].class, p.scope().tenantId(), docId, d.latestVersion());
        db.update("insert into doc_access(tenant_id,doc_id,version,actor) values (?,?,?,?)", p.scope().tenantId(), docId, d.latestVersion(), p.actor());
        audit.record(p, "DOCUMENT_READ_CONTENT", "doc_document", docId.toString(), "document_management", "READ");
        return new Content(docId, d.latestVersion(), d.contentType(), d.sha256(), bytes);
    }

    @Transactional
    public DocumentView hold(Principal p, UUID docId, boolean place, String reference) {
        gate.require(p, "DOCUMENT_HOLD", PRIVACY);
        Check.match(reference, Check.REF, "reference");
        DocumentView d = view(p, docId);
        if (d.legalHold() == place) return d;
        if (d.state().equals("DISPOSED")) throw gate.reject(p, "DOCUMENT_HOLD", "doc_document", docId.toString(), "document_management", "DOCUMENT_DISPOSED");
        db.update("insert into doc_event(tenant_id,doc_id,state,reference,actor) values (?,?,?,?,?)", p.scope().tenantId(), docId, place ? "HOLD_PLACED" : "HOLD_RELEASED", reference, p.actor());
        audit.record(p, "DOCUMENT_HOLD", "doc_document", docId.toString(), "document_management", place ? "HOLD_PLACED" : "HOLD_RELEASED");
        return view(p, docId);
    }

    /** Disposal needs expired retention and no legal hold; a hold prevails. */
    @Transactional
    public DocumentView dispose(Principal p, UUID docId, String approvalRef, LocalDate today) {
        gate.require(p, "DOCUMENT_DISPOSE", DISPOSE);
        Check.match(approvalRef, Check.REF, "approvalRef");
        DocumentView d = view(p, docId);
        if (d.state().equals("DISPOSED")) return d;
        // A hold decided in the audit area counts the same as one placed on the document itself.
        boolean held = d.legalHold() || Boolean.TRUE.equals(db.queryForObject("select " + com.opeshealth.medisentria.foundation.audit.GovernanceRequestService.ON_HOLD.formatted("?", "'doc_document'", "?"), Boolean.class, p.scope().tenantId(), docId.toString()));
        if (held) throw gate.reject(p, "DOCUMENT_DISPOSE", "doc_document", docId.toString(), "document_management", "LEGAL_HOLD");
        if (d.retentionUntil().isAfter(today)) throw gate.reject(p, "DOCUMENT_DISPOSE", "doc_document", docId.toString(), "document_management", "RETENTION_NOT_EXPIRED");
        db.update("insert into doc_event(tenant_id,doc_id,state,reference,actor) values (?,?,'DISPOSED',?,?)", p.scope().tenantId(), docId, approvalRef, p.actor());
        audit.record(p, "DOCUMENT_DISPOSE", "doc_document", docId.toString(), "document_management", "DISPOSED");
        return view(p, docId);
    }
    @Transactional
    public DocumentView dispose(Principal p, UUID docId, String approvalRef) { return dispose(p, docId, approvalRef, LocalDate.now()); }

    @Transactional(readOnly = true)
    public DocumentView detail(Principal p, UUID id) { gate.require(p, "DOCUMENT_READ", READ); return view(p, id); }

    @Transactional(readOnly = true)
    public List<DocumentView> list(Principal p, String subjectRef) { return listPage(p, subjectRef, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<DocumentView> listPage(Principal p, String subjectRef, String cursor, Integer limit) {
        gate.require(p, "DOCUMENT_LIST", READ);
        boolean all = subjectRef == null || subjectRef.isBlank();
        return Keyset.ofIds(db, "doc_document", "doc_id", all ? "" : " and subject_ref=?", p.scope().tenantId(), all ? new Object[0] : new Object[] { subjectRef }, cursor, limit, i -> view(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "DOCUMENT_REPORT", READ);
        Map<String, Long> by = new TreeMap<>(); long[] past = new long[2];
        UUID t = p.scope().tenantId();
        // Every document in one pass: its latest scan or disposal, and whether a legal hold is in force.
        db.query("select coalesce(s.state,'QUARANTINED'),coalesce(h.state='HOLD_PLACED',false),d.retention_until<=?,count(*) from doc_document d"
            + " left join (select distinct on (doc_id) doc_id,state from doc_event where tenant_id=? and state in ('CLEAN','INFECTED','DISPOSED') order by doc_id,seq desc) s on s.doc_id=d.doc_id"
            + " left join (select distinct on (doc_id) doc_id,state from doc_event where tenant_id=? and state in ('HOLD_PLACED','HOLD_RELEASED') order by doc_id,seq desc) h on h.doc_id=d.doc_id where d.tenant_id=? group by 1,2,3",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                String state = rs.getString(1); boolean hold = rs.getBoolean(2); long n = rs.getLong(4);
                by.merge(state, n, Long::sum);
                if (rs.getBoolean(3) && hold) past[0] += n;
                if (rs.getBoolean(3) && !hold && !state.equals("DISPOSED")) past[1] += n;
            }, java.sql.Date.valueOf(LocalDate.now()), t, t, t);
        return new Report(by, by.getOrDefault("QUARANTINED", 0L), by.getOrDefault("INFECTED", 0L), past[0], past[1]);
    }
}
