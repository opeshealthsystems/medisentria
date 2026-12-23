package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.imports.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The organisation unit codes of one recipient as a CSV file, and what is still missing. A file is checked row by row and stored only when every row is sound; the codes it changes are proposed
 * together and decided together by someone else, so half a file is never in force. The export can be filled in and brought back as it is.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class OrgUnitFileService {
    static final List<String> COLUMNS = List.of("kind", "code", "area", "external_org_unit", "status"), NEEDED = List.of("kind", "code", "external_org_unit");
    static final Map<String, String> KINDS = Map.of("facility", "facility:", "area", "area:", "organisation", "orgunit:");
    static final int LISTED = 200;
    private static final String PURPOSE = "government_reporting", TABLE = "gr_org_unit_batch";

    public record FileCommand(UUID batchId, String recipientRef, String fileName, String basisRef, String content) {}
    public record RowProblem(int row, String problem) {}
    public record Change(String kind, String code, String from, String to) {}
    /** problemCount and changeCount are complete; the lists stop at 200. */
    public record FileCheck(int rows, int blank, int unchanged, int changeCount, List<Change> changes, int problemCount, List<RowProblem> problems) {}
    public record BatchView(UUID batchId, String recipientRef, String fileName, String basisRef, int changes, int unchanged, int blank, String state, String proposedBy, Instant proposedAt, String decidedBy, Instant decidedAt) {}

    public record Facility(String code, String area) {}
    public record Shared(String externalOrgUnit, List<String> units) {}
    public record Closed(String kind, String code, String externalOrgUnit, String reason) {}
    /** unmapped, duplicates and closed stop at 200; their counts are complete. */
    public record Coverage(String recipientRef, boolean codesRequired, boolean blocks, int facilities, int mapped, int unmappedCount, List<Facility> unmapped, int areasMapped, boolean wholeOrganisationMapped,
                           int waiting, int duplicateCount, List<Shared> duplicates, int closedCount, List<Closed> closed) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final GovernmentReportingService reports;
    private final GeographyService geography;
    OrgUnitFileService(JdbcTemplate db, Gate gate, AuditService audit, GovernmentReportingService reports, GeographyService geography) {
        this.db = db; this.gate = gate; this.audit = audit; this.reports = reports; this.geography = geography;
    }

    // ------------------------------------------------------------------ what is there
    /** state: ACTIVATED, or why the facility cannot report. */
    private record Registered(UUID ref, String code, String area, String state) {}
    private List<Registered> facilities(Principal p) {
        return db.query("select s.facility_ref,s.official_code,s.geography_code,coalesce((select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.revision desc,e.seq desc limit 1),'SUBMITTED'),s.licence_expiry>=current_date"
            + " from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) order by s.official_code",
            (rs, i) -> new Registered(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), "ACTIVATED".equals(rs.getString(4)) && !rs.getBoolean(5) ? "LICENCE_EXPIRED" : rs.getString(4)), p.scope().tenantId());
    }
    /** source to recipient code, versions in force only. */
    private Map<String, String> inForce(Principal p, String recipient) {
        Map<String, String> out = new TreeMap<>();
        db.query("select m.source_ref,m.external_org_unit from gr_org_unit_map m where m.tenant_id=? and m.recipient_ref=? and " + GovernmentReportingService.IN_FORCE, rs -> { out.put(rs.getString(1), rs.getString(2)); }, p.scope().tenantId(), recipient);
        return out;
    }
    private static String kind(String source) { return KINDS.entrySet().stream().filter(k -> source.startsWith(k.getValue())).map(Map.Entry::getKey).findFirst().orElse("organisation"); }
    private static Function<String, String> codes(List<Registered> facilities) {
        Map<String, String> byRef = facilities.stream().collect(Collectors.toMap(f -> "facility:" + f.ref(), Registered::code));
        return s -> byRef.getOrDefault(s, s.substring(s.indexOf(':') + 1));
    }
    private GovernmentReportingAdapter adapter(Principal p, String action, String recipient) {
        Check.match(recipient, Check.REF, "recipientRef");
        return reports.route(p, recipient).orElseThrow(() -> gate.reject(p, action, TABLE, recipient, PURPOSE, "UNKNOWN_RECIPIENT"));
    }

    @Transactional(readOnly = true)
    public Coverage coverage(Principal p, String recipientRef) {
        gate.require(p, "REPORTING_ORG_UNIT_COVERAGE", GovernmentReportingService.READ);
        var adapter = adapter(p, "REPORTING_ORG_UNIT_COVERAGE", recipientRef);
        var all = facilities(p); var now = inForce(p, recipientRef); var code = codes(all);
        var active = all.stream().filter(f -> f.state().equals("ACTIVATED") || f.state().equals("LICENCE_EXPIRED")).toList();
        var unmapped = active.stream().filter(f -> !now.containsKey("facility:" + f.ref())).map(f -> new Facility(f.code(), f.area())).toList();
        Set<String> areas = geography.effectiveCodes(p.scope(), LocalDate.now());
        Map<String, String> state = all.stream().collect(Collectors.toMap(f -> "facility:" + f.ref(), Registered::state));
        List<Closed> closed = new ArrayList<>();
        now.forEach((source, external) -> {
            String why = source.startsWith("facility:") ? state.getOrDefault(source, "NOT_REGISTERED") : source.startsWith("area:") && !areas.contains(source.substring(5)) ? "AREA_NOT_IN_FORCE" : "ACTIVATED";
            if (!why.equals("ACTIVATED")) closed.add(new Closed(kind(source), code.apply(source), external, why));
        });
        // Approval refuses a code that is already in use, so a shared one is normally two proposals, or a proposal against a code in force.
        Map<String, Set<String>> users = new TreeMap<>();
        int[] waiting = new int[1];
        now.forEach((source, external) -> users.computeIfAbsent(external, k -> new TreeSet<>()).add(source));
        db.query("select m.source_ref,m.external_org_unit from gr_org_unit_map m where m.tenant_id=? and m.recipient_ref=? and not exists(select 1 from gr_org_unit_map_event e where e.tenant_id=m.tenant_id and e.map_id=m.map_id)",
            rs -> { waiting[0]++; users.computeIfAbsent(rs.getString(2), k -> new TreeSet<>()).add(rs.getString(1)); }, p.scope().tenantId(), recipientRef);
        var shared = users.entrySet().stream().filter(e -> e.getValue().size() > 1).map(e -> new Shared(e.getKey(), e.getValue().stream().map(code).toList())).toList();
        return new Coverage(recipientRef, reports.needsMap(p, adapter) || !now.isEmpty(), reports.unmappedBlocks(p), active.size(), active.size() - unmapped.size(), unmapped.size(), first(unmapped), (int) now.keySet().stream().filter(s -> s.startsWith("area:")).count(),
            now.keySet().stream().anyMatch(s -> s.startsWith("orgunit:")), waiting[0], shared.size(), first(shared), closed.size(), first(closed));
    }
    private static <T> List<T> first(List<T> all) { return all.stream().limit(LISTED).toList(); }

    /** Every active facility, every area in force and every other unit with a code; rows without a code are the ones to fill in. */
    @Transactional
    public String exportCsv(Principal p, String recipientRef) {
        gate.require(p, "REPORTING_ORG_UNIT_EXPORT", GovernmentReportingService.READ);
        adapter(p, "REPORTING_ORG_UNIT_EXPORT", recipientRef);
        var all = facilities(p); var now = inForce(p, recipientRef); var code = codes(all);
        List<List<String>> rows = new ArrayList<>(); rows.add(COLUMNS);
        for (var f : all) {
            String external = now.remove("facility:" + f.ref());
            if (external != null || f.state().equals("ACTIVATED")) rows.add(List.of("facility", f.code(), f.area(), external == null ? "" : external, external == null ? "NOT_MAPPED" : f.state().equals("ACTIVATED") ? "MAPPED" : f.state()));
        }
        for (var u : geography.unitsEffective(p.scope(), LocalDate.now())) { String external = now.remove("area:" + u.code()); rows.add(List.of("area", u.code(), u.parentCode() == null ? "" : u.parentCode(), external == null ? "" : external, external == null ? "NOT_MAPPED" : "MAPPED")); }
        now.forEach((source, external) -> rows.add(List.of(kind(source), code.apply(source), "", external, source.startsWith("area:") ? "AREA_NOT_IN_FORCE" : "MAPPED")));
        audit.record(p, "REPORTING_ORG_UNIT_EXPORT", TABLE, recipientRef, PURPOSE, "EXPORTED");
        return rows.stream().map(ImportCsv::line).collect(Collectors.joining("\r\n", "", "\r\n"));
    }

    // ------------------------------------------------------------------ a file coming in
    private record Read(FileCheck check, Map<String, String> changes) {}
    private Read read(Principal p, String action, FileCommand c) {
        Check.required(c, "command");
        var adapter = adapter(p, action, c.recipientRef());
        if (c.content() == null || c.content().isBlank() || c.content().length() > ImportService.MAX_BYTES) throw refuse(p, action, c, "IMPORT_FILE_TOO_LARGE");
        List<List<String>> rows;
        // The export opens with lines that say what the file is ("# report: ..."); they are not data.
        String text = c.content().startsWith(ImportCsv.BOM) ? c.content().substring(1) : c.content();
        while (text.startsWith("#") || text.startsWith("\"#")) { int nl = text.indexOf('\n'); text = nl < 0 ? "" : text.substring(nl + 1); }
        try { rows = ImportCsv.parse(text); } catch (IllegalArgumentException e) { throw refuse(p, action, c, "IMPORT_MALFORMED_CSV"); }
        if (rows.size() < 2) throw refuse(p, action, c, "IMPORT_NO_ROWS");
        List<String> header = rows.getFirst().stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        if (new HashSet<>(header).size() != header.size()) throw refuse(p, action, c, "IMPORT_DUPLICATE_COLUMN");
        if (!COLUMNS.containsAll(header)) throw refuse(p, action, c, "IMPORT_UNKNOWN_COLUMN");
        if (!header.containsAll(NEEDED)) throw refuse(p, action, c, "IMPORT_MISSING_COLUMN");
        if (rows.size() - 1 > ImportService.MAX_ROWS) throw refuse(p, action, c, "IMPORT_TOO_MANY_ROWS");
        int kindAt = header.indexOf("kind"), codeAt = header.indexOf("code"), externalAt = header.indexOf("external_org_unit");

        Map<String, List<Registered>> facilities = facilities(p).stream().collect(Collectors.groupingBy(Registered::code));
        Set<String> areas = geography.effectiveCodes(p.scope(), LocalDate.now());
        Map<String, String> now = inForce(p, c.recipientRef()), after = new HashMap<>(now), changes = new LinkedHashMap<>();
        Map<String, Integer> seen = new HashMap<>();
        Map<Integer, String> bad = new TreeMap<>();
        List<Change> list = new ArrayList<>();
        int blank = 0, unchanged = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            if (r.size() != header.size()) { bad.put(i, "WRONG_CELL_COUNT"); continue; }
            String kind = r.get(kindAt).trim().toLowerCase(Locale.ROOT), code = r.get(codeAt).trim(), external = r.get(externalAt).trim(), source;
            if (external.isEmpty()) { blank++; continue; } // not filled in yet; a code is never removed by leaving its cell empty
            if (!KINDS.containsKey(kind)) { bad.put(i, "UNKNOWN_KIND"); continue; }
            if (kind.equals("facility")) {
                var found = facilities.getOrDefault(code, List.of());
                if (found.size() != 1) { bad.put(i, found.isEmpty() ? "UNKNOWN_FACILITY_CODE" : "FACILITY_NOT_ELIGIBLE"); continue; }
                source = "facility:" + found.getFirst().ref();
                if (external.equals(now.get(source))) { if (seen.putIfAbsent(source, i) != null) bad.put(i, "DUPLICATE_IN_FILE"); else unchanged++; continue; } // a closed facility keeps the code it had
                if (!found.getFirst().state().equals("ACTIVATED")) { bad.put(i, "FACILITY_NOT_ELIGIBLE"); continue; }
            } else {
                source = KINDS.get(kind) + code;
                if (kind.equals("area") ? !areas.contains(code) : !GovernmentReportingService.ORG_UNIT.matcher(source).matches()) { bad.put(i, kind.equals("area") ? "UNKNOWN_AREA" : "INVALID_FORMAT"); continue; }
            }
            if (!GovernmentReportingService.EXTERNAL.matcher(external).matches() || !adapter.validOrgUnit(external)) { bad.put(i, "INVALID_RECEIVER_CODE"); continue; }
            if (seen.putIfAbsent(source, i) != null) { bad.put(i, "DUPLICATE_IN_FILE"); continue; }
            if (external.equals(now.get(source))) { unchanged++; continue; }
            changes.put(source, external); after.put(source, external); list.add(new Change(kind, code, now.get(source), external));
        }
        // Judged on the result, so two units may swap their codes in one file.
        Set<String> doubled = doubled(after);
        changes.forEach((source, external) -> { if (doubled.contains(external)) bad.putIfAbsent(seen.get(source), "ORG_UNIT_ALREADY_MAPPED"); });
        var problems = bad.entrySet().stream().map(e -> new RowProblem(e.getKey(), e.getValue())).toList();
        return new Read(new FileCheck(rows.size() - 1, blank, unchanged, list.size(), first(list), problems.size(), first(problems)), changes);
    }
    private static Set<String> doubled(Map<String, String> after) {
        Set<String> once = new HashSet<>(), twice = new HashSet<>();
        for (String x : after.values()) if (!once.add(x)) twice.add(x);
        return twice;
    }
    private static String sha256(String s) {
        try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8))); } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private RuntimeException refuse(Principal p, String action, FileCommand c, String reason) { return gate.reject(p, action, TABLE, c.batchId() == null ? c.recipientRef() : c.batchId().toString(), PURPOSE, reason); }

    /** Row numbers count the rows under the header. Nothing is stored. */
    @Transactional(readOnly = true)
    public FileCheck check(Principal p, FileCommand c) {
        gate.require(p, "REPORTING_ORG_UNIT_FILE_CHECK", GovernmentReportingService.MAP_PROPOSE);
        return read(p, "REPORTING_ORG_UNIT_FILE_CHECK", c).check();
    }

    @Transactional
    public BatchView propose(Principal p, FileCommand c) {
        gate.require(p, "REPORTING_ORG_UNIT_FILE_PROPOSE", GovernmentReportingService.MAP_PROPOSE);
        Check.required(c, "command"); Check.required(c.batchId(), "batchId"); Check.match(c.recipientRef(), Check.REF, "recipientRef"); Check.match(c.basisRef(), Check.REF, "basisRef");
        String name = Check.text(c.fileName(), 200, "fileName"), hash = sha256(c.content() == null ? "" : c.content());
        UUID t = p.scope().tenantId();
        reports.lock(p, "org-units");
        var prior = db.query("select recipient_ref,file_name,file_hash,basis_ref,proposed_by from gr_org_unit_batch where tenant_id=? and batch_id=?", (rs, i) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), t, c.batchId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(c.recipientRef(), name, hash, c.basisRef(), p.actor()))) return batch(p, c.batchId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        Read r = read(p, "REPORTING_ORG_UNIT_FILE_PROPOSE", c);
        if (r.check().problemCount() > 0) throw refuse(p, "REPORTING_ORG_UNIT_FILE_PROPOSE", c, "ORG_UNIT_FILE_HAS_PROBLEMS");
        if (r.changes().isEmpty()) throw refuse(p, "REPORTING_ORG_UNIT_FILE_PROPOSE", c, "ORG_UNIT_FILE_CHANGES_NOTHING");
        db.update("insert into gr_org_unit_batch(tenant_id,batch_id,recipient_ref,file_name,file_hash,basis_ref,changes,unchanged,blank,proposed_by) values (?,?,?,?,?,?,?,?,?,?)", t, c.batchId(), c.recipientRef(), name, hash, c.basisRef(), r.changes().size(), r.check().unchanged(), r.check().blank(), p.actor());
        Map<String, Integer> last = new HashMap<>();
        db.query("select source_ref,max(version) from gr_org_unit_map where tenant_id=? and recipient_ref=? group by 1", rs -> { last.put(rs.getString(1), rs.getInt(2)); }, t, c.recipientRef());
        db.batchUpdate("insert into gr_org_unit_map(tenant_id,map_id,recipient_ref,source_ref,external_org_unit,version,basis_ref,proposed_by,batch_id) values (?,?,?,?,?,?,?,?,?)",
            r.changes().entrySet().stream().map(e -> new Object[] { t, UUID.randomUUID(), c.recipientRef(), e.getKey(), e.getValue(), last.getOrDefault(e.getKey(), 0) + 1, c.basisRef(), p.actor(), c.batchId() }).toList());
        audit.record(p, "REPORTING_ORG_UNIT_FILE_PROPOSE", TABLE, c.batchId().toString(), PURPOSE, "PROPOSED");
        return batch(p, c.batchId());
    }

    /** All codes of the file or none. */
    @Transactional
    public BatchView decide(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "batchId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "REPORTING_ORG_UNIT_FILE_DECIDE", GovernmentReportingService.MAP_DECIDE);
        reports.lock(p, "org-units");
        BatchView v = batch(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED", why = null;
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) why = "SELF_APPROVAL";
        else if (target.equals("APPROVED")) {
            Map<String, String> after = inForce(p, v.recipientRef()), wanted = new HashMap<>();
            db.query("select source_ref,external_org_unit from gr_org_unit_map where tenant_id=? and batch_id=?", rs -> { wanted.put(rs.getString(1), rs.getString(2)); }, p.scope().tenantId(), id);
            after.putAll(wanted);
            Set<String> doubled = doubled(after), open = facilities(p).stream().filter(f -> f.state().equals("ACTIVATED")).map(f -> "facility:" + f.ref()).collect(Collectors.toSet());
            if (!db.queryForList("select 1 from gr_org_unit_map m join gr_org_unit_map n on n.tenant_id=m.tenant_id and n.recipient_ref=m.recipient_ref and n.source_ref=m.source_ref and n.version>m.version join gr_org_unit_map_event e on e.tenant_id=n.tenant_id and e.map_id=n.map_id and e.state='APPROVED'"
                + " where m.tenant_id=? and m.batch_id=? limit 1", Integer.class, p.scope().tenantId(), id).isEmpty()) why = "ORG_UNIT_CHANGED_SINCE";
            else if (wanted.values().stream().anyMatch(doubled::contains)) why = "ORG_UNIT_ALREADY_MAPPED";
            else if (wanted.keySet().stream().anyMatch(s -> s.startsWith("facility:") && !open.contains(s))) why = "FACILITY_NOT_ELIGIBLE";
        }
        if (why != null) throw gate.reject(p, "REPORTING_ORG_UNIT_FILE_DECIDE", TABLE, id.toString(), PURPOSE, why);
        db.update("insert into gr_org_unit_map_event(tenant_id,map_id,state,actor,approval_ref) select tenant_id,map_id,?,?,? from gr_org_unit_map where tenant_id=? and batch_id=?", target, p.actor(), approvalRef, p.scope().tenantId(), id);
        audit.record(p, "REPORTING_ORG_UNIT_FILE_DECIDE", TABLE, id.toString(), PURPOSE, target);
        return batch(p, id);
    }

    private static final String VIEW = "select b.batch_id,b.recipient_ref,b.file_name,b.basis_ref,b.changes,b.unchanged,b.blank,coalesce(d.state,'PROPOSED'),b.proposed_by,b.created_at,d.actor,d.occurred_at from gr_org_unit_batch b"
        + " left join lateral (select e.state,e.actor,e.occurred_at from gr_org_unit_map m join gr_org_unit_map_event e on e.tenant_id=m.tenant_id and e.map_id=m.map_id where m.tenant_id=b.tenant_id and m.batch_id=b.batch_id limit 1) d on true where b.tenant_id=?";
    private static final org.springframework.jdbc.core.RowMapper<BatchView> MAP = (rs, i) -> new BatchView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7), rs.getString(8),
        rs.getString(9), rs.getTimestamp(10).toInstant(), rs.getString(11), rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant());
    private BatchView batch(Principal p, UUID id) { return db.query(VIEW + " and b.batch_id=?", MAP, p.scope().tenantId(), id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }

    @Transactional(readOnly = true)
    public Keyset.Page<BatchView> list(Principal p, String cursor, Integer limit) {
        gate.require(p, "REPORTING_ORG_UNIT_FILE_LIST", GovernmentReportingService.READ);
        return Keyset.ofIds(db, TABLE, "batch_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, id -> batch(p, id));
    }
    /** What the approver decides on: every code of the file with the one it replaces. */
    @Transactional(readOnly = true)
    public Keyset.Page<Change> changes(Principal p, UUID id, String cursor, Integer limit) {
        gate.require(p, "REPORTING_ORG_UNIT_FILE_READ", GovernmentReportingService.READ);
        BatchView b = batch(p, id); var code = codes(facilities(p));
        // The code before: the newest approved version older than this one.
        return Keyset.ofIds(db, "gr_org_unit_map m", "m.map_id", "m.created_at", " and m.batch_id=?", p.scope().tenantId(), new Object[] { b.batchId() }, cursor, limit, map -> db.query("select m.source_ref,m.external_org_unit,(select o.external_org_unit from gr_org_unit_map o join gr_org_unit_map_event e"
            + " on e.tenant_id=o.tenant_id and e.map_id=o.map_id and e.state='APPROVED' where o.tenant_id=m.tenant_id and o.recipient_ref=m.recipient_ref and o.source_ref=m.source_ref and o.version<m.version order by o.version desc limit 1) from gr_org_unit_map m where m.tenant_id=? and m.map_id=?",
            (rs, i) -> new Change(kind(rs.getString(1)), code.apply(rs.getString(1)), rs.getString(3), rs.getString(2)), p.scope().tenantId(), map).getFirst());
    }
}
