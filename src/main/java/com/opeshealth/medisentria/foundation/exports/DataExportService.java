package com.opeshealth.medisentria.foundation.exports;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.identity.IdentityService;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService;
import com.opeshealth.medisentria.reporting.ExportService;
import com.opeshealth.medisentria.reporting.ReportExporter;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Row-level exports of the account, access, area and code registers (the audit trail has its own, AuditEvidenceService, with the same steps). The module writes the rows under its own
 * permission; the file is frozen with its recipient; someone else who may decide on that register approves it with a recent two-step sign-in; only then can it be downloaded.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class DataExportService {
    /** request: who may ask for and download the file (the module's own export permission). decide: who may release it. */
    enum Kind {
        ACCOUNT_SECURITY("account-security-events", "foundation_administration", IdentityService.EXPORT, IdentityService.EXPORT),
        TEAM_ACCESS("team-access-register", "foundation_administration", AccessService.EXPORT, AccessService.EXPORT),
        ADMINISTRATIVE_AREAS("administrative-areas", "registry_management", GeographyService.READ, GeographyService.REVIEWER),
        CODE_SETS("code-set-changes", "terminology_management", TerminologyService.EXPORT, TerminologyService.PUBLISHER);
        final String file, purpose; final Gate.Requirement request, decide;
        Kind(String file, String purpose, Gate.Requirement request, Gate.Requirement decide) { this.file = file; this.purpose = purpose; this.request = request; this.decide = decide; }
        Gate.Requirement list() {
            Set<String> roles = new HashSet<>(request.roles()), purposes = new HashSet<>(request.purposes());
            roles.addAll(decide.roles()); purposes.addAll(decide.purposes());
            return Gate.Requirement.of(roles, purposes, false);
        }
    }

    /** from and to are for account security and team access, asOf for areas, releaseId for code sets; anything else must be left out. */
    public record Command(UUID exportId, String kind, String recipientRef, String from, String to, LocalDate asOf, UUID releaseId) {}
    public record View(UUID exportId, String kind, String selection, String recipientRef, int rowCount, String contentHash, String requestedBy, Instant requestedAt, String state, String decidedBy, String approvalRef, boolean mine) {}
    public record File(String name, String hash, String content) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final IdentityService identity;
    private final AccessService access;
    private final GeographyService geography;
    private final TerminologyService terminology;
    private final ReportExporter reports;
    public DataExportService(JdbcTemplate db, Gate gate, AuditService audit, IdentityService identity, AccessService access, GeographyService geography, TerminologyService terminology, ReportExporter reports) {
        this.db = db; this.gate = gate; this.audit = audit; this.identity = identity; this.access = access; this.geography = geography; this.terminology = terminology; this.reports = reports;
    }

    private static Kind kind(String v) { return Kind.valueOf(Check.in(v, Set.of("ACCOUNT_SECURITY", "TEAM_ACCESS", "ADMINISTRATIVE_AREAS", "CODE_SETS"), "kind")); }

    private static Map<String, String> selection(Kind k, Command c) {
        Map<String, String> out = new LinkedHashMap<>();
        if (c.from() != null && !c.from().isBlank()) out.put("from", c.from());
        if (c.to() != null && !c.to().isBlank()) out.put("to", c.to());
        if (c.asOf() != null) out.put("asOf", c.asOf().toString());
        if (c.releaseId() != null) out.put("releaseId", c.releaseId().toString());
        Set<String> allowed = switch (k) { case ACCOUNT_SECURITY, TEAM_ACCESS -> Set.of("from", "to"); case ADMINISTRATIVE_AREAS -> Set.of("asOf"); case CODE_SETS -> Set.of("releaseId"); };
        if (!allowed.containsAll(out.keySet())) throw new IllegalArgumentException("Invalid selection for " + k);
        if (k == Kind.ADMINISTRATIVE_AREAS) Check.required(c.asOf(), "asOf");
        if (k == Kind.CODE_SETS) Check.required(c.releaseId(), "releaseId");
        return out;
    }

    private String rows(Principal p, Kind k, Command c) {
        return switch (k) {
            case ACCOUNT_SECURITY -> {
                Object[] b = new ListFilter(c.from(), c.to(), null, null).periodBinds(); // whole days on the country's clock
                yield identity.exportCsv(p, b[0] == null ? null : ((Timestamp) b[0]).toInstant(), b[2] == null ? null : ((Timestamp) b[2]).toInstant());
            }
            case TEAM_ACCESS -> access.exportCsv(p, new ListFilter(c.from(), c.to(), null, null));
            case ADMINISTRATIVE_AREAS -> geography.exportCsv(p, c.asOf());
            case CODE_SETS -> terminology.exportImpactCsv(p, c.releaseId());
        };
    }

    private Optional<View> find(Principal p, UUID id) {
        return db.query("select e.export_id,e.kind,e.selection,e.recipient_ref,e.row_count,e.content_hash,e.requested_by,e.created_at,d.decision,d.actor,d.approval_ref from data_export e"
            + " left join data_export_decision d on d.tenant_id=e.tenant_id and d.export_id=e.export_id where e.tenant_id=? and e.export_id=?",
            (rs, i) -> new View(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant(),
                rs.getString(9) == null ? "REQUESTED" : rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(7).equals(p.actor())), p.scope().tenantId(), id).stream().findFirst();
    }
    private void lock(Principal p, UUID id) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "data_export:" + p.scope().tenantId() + ":" + id); }

    @Transactional
    public View request(Principal p, Command c) {
        Check.required(c, "command"); Kind k = kind(c.kind());
        gate.require(p, "DATA_EXPORT_REQUEST", k.request);
        Check.required(c.exportId(), "exportId"); Check.match(c.recipientRef(), Check.REF, "recipientRef");
        Map<String, String> chosen = selection(k, c);
        String selection = String.join(";", chosen.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList());
        lock(p, c.exportId());
        var prior = find(p, c.exportId());
        if (prior.isPresent()) {
            View e = prior.get();
            if (e.mine() && e.kind().equals(k.name()) && e.selection().equals(selection) && e.recipientRef().equals(c.recipientRef())) return e;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String table = rows(p, k, c);
        Map<String, String> period = new LinkedHashMap<>(chosen);
        period.remove("releaseId");
        if (period.isEmpty()) period.put("period", "All dates");
        Map<String, String> about = reports.about(p, k.file, c.recipientRef(), period);
        if (c.releaseId() != null) about.put("release", c.releaseId().toString());
        String content = ReportExporter.heading(about) + table;
        db.update("insert into data_export(tenant_id,export_id,kind,selection,recipient_ref,row_count,content_hash,content,requested_by) values (?,?,?,?,?,?,?,?,?)", p.scope().tenantId(), c.exportId(), k.name(), selection,
            c.recipientRef(), (int) table.lines().count() - 1, ExportService.sha256(content), content, p.actor());
        audit.record(p, "DATA_EXPORT_REQUEST", "data_export", c.exportId().toString(), k.purpose, "REQUESTED");
        reports.recordRecipient(p, k.file, k.purpose, c.recipientRef());
        return find(p, c.exportId()).orElseThrow();
    }

    /** Approve or refuse: someone other than the person who asked. */
    @Transactional
    public View decide(Principal p, UUID exportId, String decision, String approvalRef) {
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        Kind k = authorised(p, exportId, "DATA_EXPORT_DECIDE", true);
        lock(p, exportId);
        View e = find(p, exportId).orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (e.state().equals(target) && approvalRef.equals(e.approvalRef()) && p.actor().equals(e.decidedBy())) return e;
        if (!e.state().equals("REQUESTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + e.state());
        if (e.mine()) throw gate.reject(p, "DATA_EXPORT_DECIDE", "data_export", exportId.toString(), k.purpose, "SELF_APPROVAL");
        db.update("insert into data_export_decision(tenant_id,export_id,decision,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), exportId, target, approvalRef, p.actor());
        audit.record(p, "DATA_EXPORT_DECIDE", "data_export", exportId.toString(), k.purpose, target);
        return find(p, exportId).orElseThrow();
    }

    @Transactional
    public Keyset.Page<View> page(Principal p, String kind, String cursor, Integer limit) {
        Kind k = kind(kind);
        gate.require(p, "DATA_EXPORT_LIST", k.list());
        return Keyset.ofIds(db, "data_export", "export_id", "created_at", " and kind=?", p.scope().tenantId(), new Object[] { k.name() }, cursor, limit, id -> find(p, id).orElseThrow());
    }

    /** The frozen file, after approval only. */
    @Transactional
    public File download(Principal p, UUID exportId) {
        Kind k = authorised(p, exportId, "DATA_EXPORT_DOWNLOAD", false);
        View e = find(p, exportId).orElseThrow(FoundationExceptions.Missing::new);
        if (!e.state().equals("APPROVED")) throw gate.reject(p, "DATA_EXPORT_DOWNLOAD", "data_export", exportId.toString(), k.purpose, "DATA_EXPORT_NOT_APPROVED");
        String content = db.queryForObject("select content from data_export where tenant_id=? and export_id=?", String.class, p.scope().tenantId(), exportId);
        audit.record(p, "DATA_EXPORT_DOWNLOAD", "data_export", exportId.toString(), k.purpose, "RELEASED");
        return new File(k.file + ".csv", e.contentHash(), content);
    }

    /** The register an export belongs to decides who may act on it. An unknown id, or another organisation's, is refused the same way for everyone who may export nothing. */
    private Kind authorised(Principal p, UUID exportId, String action, boolean deciding) {
        gate.requireAuthenticated(p, action);
        var e = find(p, exportId);
        if (e.isEmpty()) {
            if (Arrays.stream(Kind.values()).noneMatch(k -> gate.can(p, k.list()))) throw gate.deny(p, action, "data_export", "NO_ACTIVE_GRANT", "foundation_administration");
            throw new FoundationExceptions.Missing();
        }
        Kind k = Kind.valueOf(e.get().kind());
        gate.require(p, action, deciding ? k.decide : k.request);
        return k;
    }
}
