package com.opeshealth.medisentria.imports;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.facility.FacilityRegistryPort;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.imports.ImportDatasets.*;
import com.opeshealth.medisentria.logistics.CommodityService;
import com.opeshealth.medisentria.reporting.PopulationRules;
import com.opeshealth.medisentria.reporting.PopulationService;
import com.opeshealth.medisentria.workforce.HealthWorkerService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Governed bulk import centre. Upload stages a batch and validates every row on the server (types, required cells, allowed codes, references,
 * duplicates in the file and against existing records, and the uploader's facility or tenant scope); nothing reaches live tables. A reviewer
 * other than the uploader, with step-up, approves; the batch is then re-validated and committed atomically through the owning module's own
 * service (whose gates, invariants and audit apply to the reviewer). A batch commits at most once (advisory lock plus a unique terminal event)
 * and the same file cannot be staged twice while one copy is pending or committed. Row problems are codes only; the error report is CSV-injection safe.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ImportService {
    static final String PURPOSE_NAME = "data_import";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final Set<String> OFFICER_ROLES = Set.of("import_officer");
    static final Set<String> REVIEWER_ROLES = Set.of("import_reviewer");
    public static final Gate.Requirement OFFICER = Gate.Requirement.of(OFFICER_ROLES, PURPOSE, false);
    public static final Gate.Requirement REVIEWER = Gate.Requirement.of(REVIEWER_ROLES, PURPOSE, true);
    /** Display capability only (tenant-scope grants); facility-scoped officers are authorised per request by the service. */
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("import_officer", "import_reviewer"), PURPOSE, false);
    public static final int MAX_ROWS = 5000;
    public static final int MAX_BYTES = 2_000_000;
    static final int PAGE = 100;

    public record ColumnView(String key, String labelEn, String labelFr, String type, boolean required, List<String> allowed, String formatEn, String formatFr, String example) {}
    public record DatasetView(String code, String titleEn, String titleFr, String descriptionEn, String descriptionFr, String scope, List<ColumnView> columns) {}
    public record UploadCommand(UUID batchId, String dataset, String fileName, String content) {}
    public record BatchView(UUID batchId, String dataset, String fileName, String fileHash, int rowCount, int errorCount, String state, String reasonCode,
                            String uploadedBy, Instant uploadedAt, String decidedBy, Instant decidedAt) {}
    public record RowProblem(int rowNo, List<String> problems) {}
    public record Detail(BatchView batch, List<String> columns, List<RowProblem> problems, boolean moreProblems) {}
    public record Page(List<BatchView> items, Long nextCursor) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final GeographyService geography;
    private final FacilityRegistryPort registry;
    private final FacilityService facilities;
    private final HealthWorkerService workers;
    private final PopulationService population;
    private final CommodityService commodities;

    public ImportService(JdbcTemplate db, Gate gate, AuditService audit, PlatformTransactionManager txm, GeographyService geography, FacilityRegistryPort registry,
                         FacilityService facilities, HealthWorkerService workers, PopulationService population, CommodityService commodities) {
        this.db = db; this.gate = gate; this.audit = audit; this.tx = new TransactionTemplate(txm); this.geography = geography; this.registry = registry;
        this.facilities = facilities; this.workers = workers; this.population = population; this.commodities = commodities;
    }

    // ---- catalogue and templates -----------------------------------------------------------------------------------------------------------

    private void requireImportAccess(Principal p, String action) {
        gate.requireAuthenticated(p, action);
        if (!anyGrant(p, OFFICER_ROLES) && !anyGrant(p, REVIEWER_ROLES)) gate.require(p, action, OFFICER); // audited denial
    }
    /** Holds one of the roles for the import purpose at tenant scope or for at least one facility (an approved, current, unrevoked grant). Rows are then checked one by one. */
    private boolean anyGrant(Principal p, Set<String> roles) {
        List<Object> args = new ArrayList<>(List.of(p.scope().tenantId(), p.actor(), PURPOSE_NAME));
        args.addAll(roles);
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from access_grant g where g.tenant_id=? and g.subject=? and g.purpose=? and g.role in (" + Check.placeholders(roles.size()) + ")"
            + " and (g.resource_scope='tenant' or g.resource_scope like 'facility:%') and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED')))", Boolean.class, args.toArray()));
    }
    /** Reviewer gate: an import reviewer grant (row scope checked later) and recent step-up; denials are audited. */
    private void requireReviewer(Principal p, String action) {
        gate.requireAuthenticated(p, action);
        if (!anyGrant(p, REVIEWER_ROLES)) gate.require(p, action, REVIEWER);
        if (!p.hasStepUp(Instant.now())) gate.deny(p, action, "import_reviewer", "STEP_UP_REQUIRED", PURPOSE_NAME);
    }

    @Transactional(readOnly = true)
    public List<DatasetView> catalogue(Principal p) {
        requireImportAccess(p, "IMPORT_CATALOGUE_READ");
        return ImportDatasets.ALL.stream().map(ImportService::view).toList();
    }
    private static DatasetView view(Dataset d) {
        return new DatasetView(d.code(), d.titleEn(), d.titleFr(), d.descriptionEn(), d.descriptionFr(), d.scope().name(),
            d.columns().stream().map(c -> new ColumnView(c.key(), c.labelEn(), c.labelFr(), c.type().name(), c.required(), c.allowed(), c.formatEn(), c.formatFr(), c.example())).toList());
    }
    private static Dataset dataset(String code) { return ImportDatasets.find(code).orElseThrow(FoundationExceptions.Missing::new); }

    /** Template: header row of column keys and one clearly synthetic example row (refused if uploaded unchanged). */
    @Transactional(readOnly = true)
    public String template(Principal p, String code) {
        requireImportAccess(p, "IMPORT_TEMPLATE_READ");
        Dataset d = dataset(code);
        return ImportCsv.document(List.of(d.keys(), d.example()));
    }

    /** Guidance sheet: one row per column with bilingual label, type, whether required, format and example. */
    @Transactional(readOnly = true)
    public String guide(Principal p, String code) {
        requireImportAccess(p, "IMPORT_TEMPLATE_READ");
        Dataset d = dataset(code);
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("column", "label_en", "label_fr", "type", "required", "format_en", "format_fr", "example"));
        for (Column c : d.columns()) rows.add(List.of(c.key(), c.labelEn(), c.labelFr(), c.type().name(), c.required() ? "yes / oui" : "no / non", c.formatEn(), c.formatFr(), c.example()));
        return ImportCsv.document(rows);
    }

    // ---- upload and validation ---------------------------------------------------------------------------------------------------------------

    private record Parsed(List<String> header, List<List<String>> rows, List<List<String>> raw) {}
    private static Parsed parse(Principal p, Gate gate, Dataset d, String content, String res) {
        List<List<String>> all;
        try { all = ImportCsv.parse(content); } catch (IllegalArgumentException ex) { throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_MALFORMED_CSV"); }
        if (all.isEmpty()) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_NO_ROWS");
        List<String> header = all.getFirst().stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        if (new HashSet<>(header).size() != header.size()) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_DUPLICATE_COLUMN");
        for (String h : header) if (!d.keys().contains(h)) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_UNKNOWN_COLUMN");
        for (String k : d.keys()) if (!header.contains(k)) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_MISSING_COLUMN");
        List<List<String>> rows = all.subList(1, all.size());
        if (rows.isEmpty()) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_NO_ROWS");
        if (rows.size() > MAX_ROWS) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_TOO_MANY_ROWS");
        // Reorder each row into the dataset's column order.
        List<List<String>> ordered = new ArrayList<>();
        for (List<String> r : rows) {
            if (r.size() != header.size()) { ordered.add(null); continue; }
            List<String> o = new ArrayList<>();
            for (String k : d.keys()) o.add(r.get(header.indexOf(k)).trim());
            ordered.add(o);
        }
        return new Parsed(d.keys(), ordered, rows);
    }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private void lock(String key) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, key); }

    @Transactional
    public BatchView upload(Principal p, UploadCommand c) {
        Check.required(c, "command");
        Dataset d = dataset(c.dataset());
        gate.requireAuthenticated(p, "IMPORT_UPLOAD");
        if (!anyGrant(p, OFFICER_ROLES)) gate.require(p, "IMPORT_UPLOAD", OFFICER);
        gate.require(p, "IMPORT_UPLOAD", d.write());
        Check.required(c.batchId(), "batchId"); Check.text(c.fileName(), 200, "fileName");
        if (c.content() == null || c.content().isEmpty() || c.content().length() > MAX_BYTES) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", c.batchId().toString(), PURPOSE_NAME, "IMPORT_FILE_TOO_LARGE");
        UUID t = p.scope().tenantId();
        String res = c.batchId().toString();
        String hash = sha256(c.content().startsWith(ImportCsv.BOM) ? c.content().substring(1) : c.content());
        lock("import_batch:" + t + ":" + c.batchId());
        var prior = db.query("select dataset,file_hash from import_batch where tenant_id=? and batch_id=?", (rs, n) -> List.of(rs.getString(1), rs.getString(2)), t, c.batchId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(d.code(), hash))) return batch(p, c.batchId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        lock("import_file:" + t + ":" + d.code() + ":" + hash);
        Boolean pending = db.queryForObject("select exists(select 1 from import_batch b where b.tenant_id=? and b.dataset=? and b.file_hash=? and " + STATE + " in ('VALIDATED','COMMITTED'))",
            Boolean.class, t, d.code(), hash);
        if (Boolean.TRUE.equals(pending)) throw gate.reject(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, "IMPORT_DUPLICATE_FILE");
        Parsed parsed = parse(p, gate, d, c.content(), res);
        List<List<String>> problems = validate(p, d, parsed.rows(), OFFICER_ROLES);
        int errors = (int) problems.stream().filter(x -> !x.isEmpty()).count();
        db.update("insert into import_batch(tenant_id,batch_id,dataset,file_name,file_hash,row_count,error_count,uploaded_by) values (?,?,?,?,?,?,?,?)",
            t, c.batchId(), d.code(), c.fileName().trim(), hash, parsed.rows().size(), errors, p.actor());
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < parsed.rows().size(); i++) {
            List<String> r = parsed.rows().get(i);
            rows.add(new Object[]{t, c.batchId(), i + 1, ImportCsv.store(r == null ? parsed.raw().get(i) : r), problems.get(i).isEmpty() ? null : String.join(";", problems.get(i))});
        }
        db.batchUpdate("insert into import_row(tenant_id,batch_id,row_no,line,problems) values (?,?,?,?,?)", rows);
        String state = errors == 0 ? "VALIDATED" : "INVALID";
        db.update("insert into import_event(tenant_id,batch_id,state,actor) values (?,?,?,?)", t, c.batchId(), state, p.actor());
        audit.record(p, "IMPORT_UPLOAD", "import_batch", res, PURPOSE_NAME, state);
        return batch(p, c.batchId());
    }

    /** Problem codes for every row (empty list when the row is sound). A null row had the wrong number of cells. */
    List<List<String>> validate(Principal p, Dataset d, List<List<String>> rows, Set<String> scopeRoles) {
        UUID t = p.scope().tenantId();
        List<List<String>> out = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        Map<String, Boolean> scopeCache = new HashMap<>();
        boolean tenantScope = gate.can(p, new Gate.Requirement(scopeRoles, Gate.TENANT, PURPOSE, false));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Set<String> inForce = null;
        Map<String, Long> lastVersion = new HashMap<>();
        List<String> example = d.example();
        List<String> firstVersionFields = null;
        for (List<String> r : rows) {
            List<String> pr = new ArrayList<>();
            out.add(pr);
            if (r == null) { pr.add("WRONG_CELL_COUNT"); continue; }
            if (r.equals(example)) { pr.add("EXAMPLE_ROW"); continue; }
            Map<String, String> v = new HashMap<>();
            for (int i = 0; i < d.columns().size(); i++) {
                Column col = d.columns().get(i);
                v.put(col.key(), r.get(i));
                String bad = ImportDatasets.typeProblem(col, r.get(i));
                if (bad != null) pr.add(col.key() + ":" + bad);
            }
            if (!pr.isEmpty()) continue;
            String key = String.join("|", d.uniqueKey().stream().map(v::get).toList());
            if (seen.putIfAbsent(key, out.size()) != null) pr.add("DUPLICATE_IN_FILE");
            // Scope: tenant-wide grant, or (facility datasets) a grant for the facility named in the row.
            if (!tenantScope) {
                boolean ok = d.scope() == ScopeKind.FACILITY && scopeCache.computeIfAbsent(v.get(d.facilityColumn()),
                    f -> gate.can(p, new Gate.Requirement(scopeRoles, "facility:" + f.toLowerCase(Locale.ROOT), PURPOSE, false)));
                if (!ok) { pr.add("OUT_OF_SCOPE"); continue; }
            }
            switch (d.code()) {
                case ImportDatasets.FACILITIES -> {
                    if (inForce == null) inForce = geography.effectiveCodes(p.scope(), today);
                    if (LocalDate.parse(v.get("licence_expiry")).isBefore(today)) pr.add("licence_expiry:LICENCE_EXPIRED");
                    if (!inForce.contains(v.get("geography_code"))) pr.add("geography_code:GEOGRAPHY_NOT_EFFECTIVE");
                    if (registry.lookup(v.get("official_code")).isEmpty()) pr.add("official_code:UNKNOWN_OFFICIAL_CODE");
                    if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from facility_submission s where s.tenant_id=? and s.official_code=?"
                        + " and coalesce((select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.seq desc limit 1),'SUBMITTED')<>'REJECTED')",
                        Boolean.class, t, v.get("official_code")))) pr.add("ALREADY_EXISTS");
                }
                case ImportDatasets.HEALTH_WORKERS, ImportDatasets.CHW_ROSTER -> {
                    String f = v.get("facility_ref").toLowerCase(Locale.ROOT);
                    if (!facilityExists(t, f)) pr.add("facility_ref:UNKNOWN_FACILITY");
                    if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from hw_worker where tenant_id=? and practitioner_ref=? and facility_ref=?)",
                        Boolean.class, t, v.get("practitioner_ref"), f))) pr.add("ALREADY_EXISTS");
                }
                case ImportDatasets.POPULATION -> {
                    if (inForce == null) inForce = geography.effectiveCodes(p.scope(), today);
                    List<String> fields = List.of(v.get("reference_year"), v.get("kind"), v.get("source"), v.get("method"), v.get("projection_method"), ImportDatasets.decimal(v.get("confidence_level")).stripTrailingZeros().toPlainString());
                    if (firstVersionFields == null) firstVersionFields = fields; else if (!firstVersionFields.equals(fields)) pr.add("INCONSISTENT_VERSION_FIELDS");
                    long year = Long.parseLong(v.get("reference_year"));
                    if (year < 1950 || year > 2100) pr.add("reference_year:OUT_OF_RANGE");
                    else if ("ESTIMATE".equals(v.get("kind")) && year > today.getYear()) pr.add("reference_year:ESTIMATE_FOR_FUTURE_YEAR");
                    if ("PROJECTION".equals(v.get("kind")) == v.get("projection_method").isEmpty()) pr.add("projection_method:REQUIRED_FOR_PROJECTION_ONLY");
                    BigDecimal conf = ImportDatasets.decimal(v.get("confidence_level"));
                    if (conf.compareTo(BigDecimal.valueOf(50)) < 0 || conf.compareTo(new BigDecimal("99.9")) > 0) pr.add("confidence_level:OUT_OF_RANGE");
                    if (!inForce.contains(v.get("area_code"))) pr.add("area_code:GEOGRAPHY_NOT_EFFECTIVE");
                    String cellProblem = PopulationRules.problem(List.of(new PopulationRules.Cell(v.get("area_code"), v.get("age_band"), v.get("sex"),
                        Long.parseLong(v.get("population")), Long.parseLong(v.get("ci_lower")), Long.parseLong(v.get("ci_upper")))));
                    if (cellProblem != null) pr.add(cellProblem + ":INVALID_VALUE");
                }
                case ImportDatasets.COMMODITY_STOCK -> {
                    String f = v.get("facility_ref").toLowerCase(Locale.ROOT);
                    if (!facilityExists(t, f)) pr.add("facility_ref:UNKNOWN_FACILITY");
                    if (ImportDatasets.decimal(v.get("quantity")).signum() < 0) pr.add("quantity:NEGATIVE");
                    String use = v.get("avg_daily_use");
                    if (!use.isEmpty() && ImportDatasets.decimal(use).signum() < 0) pr.add("avg_daily_use:NEGATIVE");
                    if (Instant.parse(v.get("observed_at")).isAfter(Instant.now().plus(5, ChronoUnit.MINUTES))) pr.add("observed_at:IN_FUTURE");
                    long ver = Long.parseLong(v.get("source_version"));
                    if (ver < 1) pr.add("source_version:OUT_OF_RANGE");
                    String pos = v.get("product_code") + "|" + v.get("lot_ref") + "|" + f;
                    Long last = lastVersion.get(pos);
                    if (last == null) last = db.queryForObject("select max(source_version) from cm_snapshot where tenant_id=? and product_code=? and lot_ref=? and location_ref=?",
                        Long.class, t, v.get("product_code"), v.get("lot_ref"), "facility:" + f);
                    if (last != null && ver <= last) pr.add("source_version:STALE_SOURCE_VERSION");
                    else lastVersion.put(pos, ver);
                }
                default -> throw new IllegalStateException();
            }
        }
        if (d.code().equals(ImportDatasets.POPULATION) && out.stream().allMatch(List::isEmpty)) {
            List<PopulationRules.Cell> cells = new ArrayList<>();
            for (List<String> r : rows) cells.add(new PopulationRules.Cell(r.get(6), r.get(7), r.get(8), Long.parseLong(r.get(9)), Long.parseLong(r.get(10)), Long.parseLong(r.get(11))));
            String whole = PopulationRules.problem(cells);
            if (whole != null) out.getFirst().add("FILE:" + whole + ":INVALID_VALUE");
        }
        return out;
    }
    private boolean facilityExists(UUID t, String facilityRef) {
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from facility_submission where tenant_id=? and facility_ref=?::uuid)", Boolean.class, t, facilityRef));
    }

    // ---- review and commit ---------------------------------------------------------------------------------------------------------------------

    private static final class CommitFailure extends RuntimeException {
        final String reason;
        CommitFailure(String reason) { super(reason, null, false, false); this.reason = reason; }
    }

    /** Approve and commit. Re-validates against current records, then writes every row through the owning service in one transaction. */
    public BatchView approve(Principal p, UUID batchId) {
        try {
            return tx.execute(s -> commit(p, batchId));
        } catch (CommitFailure f) {
            tx.executeWithoutResult(s -> {
                DatabaseScope.bind(db, p.scope());
                lock("import_batch:" + p.scope().tenantId() + ":" + batchId);
                if (!"VALIDATED".equals(state(p.scope().tenantId(), batchId))) return;
                db.update("insert into import_event(tenant_id,batch_id,state,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), batchId, "COMMIT_FAILED", f.reason, p.actor());
                audit.record(p, "IMPORT_COMMIT", "import_batch", batchId.toString(), PURPOSE_NAME, "COMMIT_FAILED");
            });
            throw new FoundationExceptions.Rejected("IMPORT_COMMIT_FAILED");
        }
    }

    private BatchView commit(Principal p, UUID batchId) {
        requireReviewer(p, "IMPORT_APPROVE");
        UUID t = p.scope().tenantId();
        String res = batchId.toString();
        lock("import_batch:" + t + ":" + batchId);
        BatchView b = batch(p, batchId);
        if ("COMMITTED".equals(b.state())) throw new FoundationExceptions.Conflict("IMPORT_ALREADY_COMMITTED");
        if (!"VALIDATED".equals(b.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + b.state());
        if (b.uploadedBy().equals(p.actor())) throw gate.reject(p, "IMPORT_APPROVE", "import_batch", res, PURPOSE_NAME, "SELF_APPROVAL");
        Dataset d = dataset(b.dataset());
        List<List<String>> rows = db.query("select line from import_row where tenant_id=? and batch_id=? order by row_no", (rs, n) -> ImportCsv.restore(rs.getString(1)), t, batchId);
        List<List<String>> problems = validate(p, d, rows, REVIEWER_ROLES);
        if (problems.stream().anyMatch(x -> x.contains("OUT_OF_SCOPE"))) throw gate.reject(p, "IMPORT_APPROVE", "import_batch", res, PURPOSE_NAME, "IMPORT_OUT_OF_SCOPE");
        if (problems.stream().anyMatch(x -> !x.isEmpty())) throw gate.reject(p, "IMPORT_APPROVE", "import_batch", res, PURPOSE_NAME, "IMPORT_REVALIDATION_FAILED");
        for (int i = 0; i < rows.size(); i++) {
            try { write(p, d, batchId, i + 1, rows.get(i), rows); }
            catch (FoundationExceptions.Rejected ex) { throw new CommitFailure("ROW_" + (i + 1) + ":" + ex.reason()); }
            catch (FoundationExceptions.Conflict ex) { throw new CommitFailure("ROW_" + (i + 1) + ":" + ex.reason()); }
            catch (FoundationExceptions.Denied ex) { throw new CommitFailure("ROW_" + (i + 1) + ":" + ex.reason()); }
            catch (IllegalArgumentException ex) { throw new CommitFailure("ROW_" + (i + 1) + ":INVALID_REQUEST"); }
            if (d.code().equals(ImportDatasets.POPULATION)) break; // one version carries every row
        }
        db.update("insert into import_event(tenant_id,batch_id,state,actor) values (?,?,?,?)", t, batchId, "COMMITTED", p.actor());
        audit.record(p, "IMPORT_COMMIT", "import_batch", res, PURPOSE_NAME, "COMMITTED");
        return batch(p, batchId);
    }

    static UUID rowId(UUID batchId, int rowNo) { return UUID.nameUUIDFromBytes(("import:" + batchId + ":" + rowNo).getBytes(StandardCharsets.UTF_8)); }

    private void write(Principal p, Dataset d, UUID batchId, int rowNo, List<String> r, List<List<String>> all) {
        Map<String, String> v = new HashMap<>();
        for (int i = 0; i < d.keys().size(); i++) v.put(d.keys().get(i), r.get(i));
        UUID id = rowId(batchId, rowNo);
        switch (d.code()) {
            case ImportDatasets.FACILITIES -> facilities.submit(p, new FacilityService.SubmitCommand(id, 1, v.get("official_code"), v.get("licence_ref"),
                LocalDate.parse(v.get("licence_expiry")), v.get("geography_code"), v.get("representative_ref")));
            case ImportDatasets.HEALTH_WORKERS -> workers.invite(p, id, v.get("practitioner_ref"), v.get("facility_ref").toLowerCase(Locale.ROOT), v.get("cadre_code"));
            case ImportDatasets.CHW_ROSTER -> workers.invite(p, id, v.get("practitioner_ref"), v.get("facility_ref").toLowerCase(Locale.ROOT), ImportDatasets.CHW_CADRE);
            case ImportDatasets.POPULATION -> {
                List<PopulationService.LineInput> lines = new ArrayList<>();
                for (List<String> x : all) lines.add(new PopulationService.LineInput(x.get(6), x.get(7), x.get(8), Long.parseLong(x.get(9)), Long.parseLong(x.get(10)), Long.parseLong(x.get(11))));
                String pm = v.get("projection_method");
                population.propose(p, new PopulationService.ProposeCommand(batchId, Integer.parseInt(v.get("reference_year")), v.get("kind"), v.get("source"), v.get("method"),
                    pm.isEmpty() ? null : pm, ImportDatasets.decimal(v.get("confidence_level")), null, null, lines));
            }
            case ImportDatasets.COMMODITY_STOCK -> {
                String exp = v.get("expiry_date"), use = v.get("avg_daily_use");
                commodities.receive(p, id, v.get("product_code"), v.get("lot_ref"), "facility:" + v.get("facility_ref").toLowerCase(Locale.ROOT), ImportDatasets.decimal(v.get("quantity")),
                    v.get("unit"), Instant.parse(v.get("observed_at")), Long.parseLong(v.get("source_version")), exp.isEmpty() ? null : LocalDate.parse(exp), ImportDatasets.decimal(use));
            }
            default -> throw new IllegalStateException();
        }
    }

    /** Whether the reviewer's grants cover every row of the batch: a tenant-scope grant, or (facility datasets) a grant for each row's facility. Malformed rows need tenant scope. */
    private boolean reviewerCovers(Principal p, Dataset d, UUID t, UUID batchId) {
        if (gate.can(p, new Gate.Requirement(REVIEWER_ROLES, Gate.TENANT, PURPOSE, false))) return true;
        if (d.scope() != ScopeKind.FACILITY) return false;
        int col = d.keys().indexOf(d.facilityColumn());
        Set<String> facilities = new HashSet<>();
        for (List<String> r : db.query("select line from import_row where tenant_id=? and batch_id=? order by row_no", (rs, n) -> ImportCsv.restore(rs.getString(1)), t, batchId)) {
            if (r.size() != d.keys().size()) return false;
            facilities.add(r.get(col).trim().toLowerCase(Locale.ROOT));
        }
        for (String f : facilities) if (!gate.can(p, new Gate.Requirement(REVIEWER_ROLES, "facility:" + f, PURPOSE, false))) return false;
        return true;
    }

    @Transactional
    public BatchView reject(Principal p, UUID batchId, String reasonCode) {
        requireReviewer(p, "IMPORT_REJECT");
        Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        lock("import_batch:" + t + ":" + batchId);
        BatchView b = batch(p, batchId);
        if (!reviewerCovers(p, dataset(b.dataset()), t, batchId)) throw new FoundationExceptions.Missing(); // never reveal or touch another scope's batch
        if ("REJECTED".equals(b.state())) return b;
        if (!"VALIDATED".equals(b.state()) && !"INVALID".equals(b.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + b.state());
        db.update("insert into import_event(tenant_id,batch_id,state,reason_code,actor) values (?,?,?,?,?)", t, batchId, "REJECTED", reasonCode, p.actor());
        audit.record(p, "IMPORT_REJECT", "import_batch", batchId.toString(), PURPOSE_NAME, "REJECTED");
        return batch(p, batchId);
    }

    // ---- reads ---------------------------------------------------------------------------------------------------------------------------------

    private static final String STATE = "(select e.state from import_event e where e.tenant_id=b.tenant_id and e.batch_id=b.batch_id order by e.seq desc limit 1)";
    private static final String SELECT = "select b.batch_id,b.dataset,b.file_name,b.file_hash,b.row_count,b.error_count," + STATE + " as state,"
        + "(select e.reason_code from import_event e where e.tenant_id=b.tenant_id and e.batch_id=b.batch_id order by e.seq desc limit 1),b.uploaded_by,b.uploaded_at,"
        + "(select e.actor from import_event e where e.tenant_id=b.tenant_id and e.batch_id=b.batch_id and e.state in ('COMMITTED','REJECTED','COMMIT_FAILED')),"
        + "(select e.occurred_at from import_event e where e.tenant_id=b.tenant_id and e.batch_id=b.batch_id and e.state in ('COMMITTED','REJECTED','COMMIT_FAILED')),b.seq from import_batch b ";
    private static BatchView map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new BatchView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getString(7), rs.getString(8),
            rs.getString(9), rs.getTimestamp(10).toInstant(), rs.getString(11), rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant());
    }
    private String state(UUID t, UUID batchId) {
        return db.queryForObject("select " + STATE + " from import_batch b where b.tenant_id=? and b.batch_id=?", String.class, t, batchId);
    }
    private BatchView batch(Principal p, UUID id) {
        DatabaseScope.bind(db, p.scope());
        var rows = db.query(SELECT + "where b.tenant_id=? and b.batch_id=?", ImportService::map, p.scope().tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    /** Tenant-scope officers and reviewers see every batch; facility-scoped officers see only their own uploads. */
    private boolean seesAll(Principal p) {
        return gate.can(p, new Gate.Requirement(OFFICER_ROLES, Gate.TENANT, PURPOSE, false)) || gate.can(p, new Gate.Requirement(REVIEWER_ROLES, Gate.TENANT, PURPOSE, false));
    }
    private BatchView readable(Principal p, UUID id) {
        requireImportAccess(p, "IMPORT_BATCH_READ");
        BatchView b = batch(p, id);
        if (!seesAll(p) && !b.uploadedBy().equals(p.actor())) throw new FoundationExceptions.Missing();
        return b;
    }

    /** Batches newest first, filtered in SQL (state, dataset, own uploads) before the page limit; keyset cursor on the batch sequence. */
    @Transactional(readOnly = true)
    public Page batches(Principal p, String state, String datasetCode, Long cursor) {
        requireImportAccess(p, "IMPORT_BATCH_READ");
        if (state != null) Check.in(state, Set.of("VALIDATED", "INVALID", "COMMITTED", "REJECTED", "COMMIT_FAILED"), "state");
        if (datasetCode != null) dataset(datasetCode);
        List<Object> args = new ArrayList<>(List.of(p.scope().tenantId()));
        StringBuilder where = new StringBuilder("where b.tenant_id=?");
        if (!seesAll(p)) { where.append(" and b.uploaded_by=?"); args.add(p.actor()); }
        if (state != null) { where.append(" and ").append(STATE).append("=?"); args.add(state); }
        if (datasetCode != null) { where.append(" and b.dataset=?"); args.add(datasetCode); }
        if (cursor != null) { where.append(" and b.seq<?"); args.add(cursor); }
        List<Long> seqs = new ArrayList<>();
        var items = db.query(SELECT + where + " order by b.seq desc limit " + (PAGE + 1), (rs, n) -> { seqs.add(rs.getLong(13)); return map(rs, n); }, args.toArray());
        if (items.size() > PAGE) return new Page(items.subList(0, PAGE), seqs.get(PAGE - 1));
        return new Page(items, null);
    }

    @Transactional(readOnly = true)
    public Detail detail(Principal p, UUID id) {
        BatchView b = readable(p, id);
        var problems = db.query("select row_no,problems from import_row where tenant_id=? and batch_id=? and problems is not null order by row_no limit 501",
            (rs, n) -> new RowProblem(rs.getInt(1), List.of(rs.getString(2).split(";"))), p.scope().tenantId(), id);
        boolean more = problems.size() > 500;
        return new Detail(b, dataset(b.dataset()).keys(), more ? problems.subList(0, 500) : problems, more);
    }

    /** Every row with a problem (no cap), with its codes and original cells; formula-leading cells are neutralised. */
    @Transactional
    public String errorReport(Principal p, UUID id) {
        BatchView b = readable(p, id);
        Dataset d = dataset(b.dataset());
        List<List<String>> out = new ArrayList<>();
        List<String> header = new ArrayList<>(List.of("line", "problems")); header.addAll(d.keys());
        out.add(header);
        db.query("select row_no,problems,line from import_row where tenant_id=? and batch_id=? and problems is not null order by row_no", rs -> {
            List<String> r = new ArrayList<>(List.of(String.valueOf(rs.getInt(1) + 1), rs.getString(2)));
            r.addAll(ImportCsv.restore(rs.getString(3)));
            out.add(r);
        }, p.scope().tenantId(), id);
        audit.record(p, "IMPORT_ERROR_REPORT", "import_batch", id.toString(), PURPOSE_NAME, "EXPORTED");
        return ImportCsv.document(out);
    }
}
