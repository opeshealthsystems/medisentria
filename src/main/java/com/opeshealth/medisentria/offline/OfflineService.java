package com.opeshealth.medisentria.offline;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.healthcore.sync.clock.HybridLogicalClock;
import com.opeshealth.healthcore.sync.clock.HybridLogicalClock.HlcStamp;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-19 offline operations. Invariants: nothing final is decided offline (only DRAFT captures are accepted); every transaction is signed by the
 * enrolled device key and keeps its source timestamp and clock stamp; a revoked or expired device is refused; a replayed batch changes nothing and a
 * reused sequence number with different content is refused; a stamp from a clock far in the future is quarantined before it can move the server clock;
 * and two edits made against the same base version are a conflict for a person to resolve. The HealthCore hybrid logical clock orders events,
 * but ordering is never used to choose a winner.
 * Gaps (recorded in traceability): only a generic versioned-record ledger is synchronised; no clinical workflow is offline-ready until a module
 * registers an offline-safe kind. Reference data carries a SHA-256 digest, not a signature, because signing needs key custody (REL-05).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class OfflineService {
    static final Set<String> PURPOSE = Set.of("offline_operations");
    public static final Gate.Requirement ENROLL = Gate.Requirement.of(Set.of("device_admin"), PURPOSE, false);
    public static final Gate.Requirement REVOKE = Gate.Requirement.of(Set.of("device_admin"), PURPOSE, true);
    public static final Gate.Requirement SYNC = Gate.Requirement.of(Set.of("device_operator"), PURPOSE, false);
    public static final Gate.Requirement RESOLVE = Gate.Requirement.of(Set.of("facility_integration_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("device_admin", "facility_integration_officer"), PURPOSE, false);

    public static final int MAX_BATCH = 200;
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    public record DeviceView(UUID deviceRef, String label, String operatorSubject, String keyId, Instant expiresAt, String state, String enrolledBy, long lastLocalSeq) {}
    public record Tx(long localSeq, String subjectRef, int baseVersion, String finality, String contentDigest, long capturedAtMs, String hlc, String signature) {}
    public record TxResult(long localSeq, String outcome, String reason, Integer appliedVersion, String serverHlc) {}
    public record BatchResult(UUID deviceRef, List<TxResult> results, long acceptedThrough) {}
    public record TxView(long localSeq, String subjectRef, int baseVersion, String finality, Instant capturedAt, String deviceHlc, String serverHlc, String outcome, String reason, Integer appliedVersion, Instant receivedAt, String resolution) {}
    public record ReferenceData(UUID deviceRef, Instant generatedAt, Instant validUntil, List<String> facilityCodes, List<String> approvedPolicyCodes, String digest) {}
    public record Report(Map<String, Long> devicesByState, long wipeOutstanding, long transactions, long applied, long conflictsOpen, Map<String, Long> rejectedByReason, long maxBacklogSeconds, List<UUID> rejectedDevices) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private volatile LongSupplier wall = System::currentTimeMillis;
    private final HybridLogicalClock clock = new HybridLogicalClock("srv-" + UUID.randomUUID().toString().substring(0, 8), () -> wall.getAsLong());
    public OfflineService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    /** Test seam: the wall clock used for expiry, skew and the server clock. */
    void useWallClock(LongSupplier w) { this.wall = w; }
    private Instant now() { return Instant.ofEpochMilli(wall.getAsLong()); }

    // ------------------------------------------------------------------ devices
    static final int MAX_DEVICE_LINKS = 50;
    private static final String STATE = "coalesce((select e.state from offline_device_event e where e.tenant_id=d.tenant_id and e.device_ref=d.device_ref order by e.seq desc limit 1),'ENROLLED')";

    private static String keyId(String publicKeyB64) { return hex(sha256(publicKeyB64.getBytes(StandardCharsets.UTF_8))).substring(0, 32); }
    private static byte[] sha256(byte[] b) { try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (Exception e) { throw new IllegalStateException(e); } }
    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    private DeviceView device(Principal p, UUID id) {
        var r = db.query("select d.label,d.operator_subject,d.key_id,d.expires_at,d.enrolled_by," + STATE + " as st,coalesce((select max(t.local_seq) from offline_tx t where t.tenant_id=d.tenant_id and t.device_ref=d.device_ref),0) as ls from offline_device d where d.tenant_id=? and d.device_ref=?",
            (rs, i) -> {
                Instant exp = rs.getTimestamp(4).toInstant(); String st = rs.getString("st");
                if (st.equals("ENROLLED") && !exp.isAfter(now())) st = "EXPIRED";
                return new DeviceView(id, rs.getString(1), rs.getString(2), rs.getString(3), exp, st, rs.getString(5), rs.getLong("ls"));
            }, p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public DeviceView enroll(Principal p, UUID deviceRef, String label, String operatorSubject, String publicKeyB64, Instant expiresAt) {
        gate.require(p, "OFFLINE_ENROLL", ENROLL);
        Check.required(deviceRef, "deviceRef"); Check.text(label, 120, "label"); Check.match(operatorSubject, Check.OPAQUE, "operatorSubject"); Check.required(publicKeyB64, "publicKey"); Check.required(expiresAt, "expiresAt");
        try { KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64))); }
        catch (Exception e) { throw new IllegalArgumentException("Invalid publicKey"); }
        String kid = keyId(publicKeyB64);
        var prior = db.query("select label,operator_subject,key_id,expires_at from offline_device where tenant_id=? and device_ref=?", (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant() }, p.scope().tenantId(), deviceRef);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(label) && o[1].equals(operatorSubject) && o[2].equals(kid) && ((Instant) o[3]).equals(expiresAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS))) return device(p, deviceRef);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        // Only a new enrolment is checked against the window and today's limit: repeating one that already succeeded must still succeed.
        if (!expiresAt.isAfter(now()) || expiresAt.isAfter(now().plus(Duration.ofDays(Settings.value(db, p.scope().tenantId(), Setting.OFFLINE_ENROLMENT_DAYS))))) throw new IllegalArgumentException("Invalid expiresAt");
        if (!db.queryForList("select 1 from offline_device where tenant_id=? and key_id=?", Integer.class, p.scope().tenantId(), kid).isEmpty()) throw new FoundationExceptions.Conflict("KEY_ALREADY_ENROLLED");
        db.update("insert into offline_device(tenant_id,device_ref,label,operator_subject,public_key,key_id,expires_at,enrolled_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), deviceRef, label, operatorSubject, publicKeyB64, kid, Timestamp.from(expiresAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS)), p.actor()); // PostgreSQL keeps microseconds; store exactly that, never a rounded value
        audit.record(p, "OFFLINE_ENROLL", "offline_device", deviceRef.toString(), "offline_operations", "ENROLLED");
        return device(p, deviceRef);
    }

    @Transactional
    public DeviceView revoke(Principal p, UUID deviceRef, String reasonRef) {
        gate.require(p, "OFFLINE_REVOKE", REVOKE);
        Check.match(reasonRef, Check.REF, "reasonRef");
        DeviceView d = device(p, deviceRef);
        if (d.state().equals("REVOKED") || d.state().equals("WIPE_CONFIRMED")) return d;
        db.update("insert into offline_device_event(tenant_id,device_ref,state,reference,actor) values (?,?,'REVOKED',?,?)", p.scope().tenantId(), deviceRef, reasonRef, p.actor());
        audit.record(p, "OFFLINE_REVOKE", "offline_device", deviceRef.toString(), "offline_operations", "REVOKED");
        return device(p, deviceRef);
    }

    /** Records evidence that the device was securely wiped after revocation. */
    @Transactional
    public DeviceView confirmWipe(Principal p, UUID deviceRef, String evidenceRef) {
        gate.require(p, "OFFLINE_WIPE", REVOKE);
        Check.match(evidenceRef, Check.REF, "evidenceRef");
        DeviceView d = device(p, deviceRef);
        if (d.state().equals("WIPE_CONFIRMED")) return d;
        if (!d.state().equals("REVOKED")) throw gate.reject(p, "OFFLINE_WIPE", "offline_device", deviceRef.toString(), "offline_operations", "NOT_REVOKED");
        db.update("insert into offline_device_event(tenant_id,device_ref,state,reference,actor) values (?,?,'WIPE_CONFIRMED',?,?)", p.scope().tenantId(), deviceRef, evidenceRef, p.actor());
        audit.record(p, "OFFLINE_WIPE", "offline_device", deviceRef.toString(), "offline_operations", "WIPE_CONFIRMED");
        return device(p, deviceRef);
    }

    @Transactional(readOnly = true)
    public DeviceView detail(Principal p, UUID id) { gate.require(p, "OFFLINE_READ", READ); return device(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<DeviceView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<DeviceView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "OFFLINE_LIST", READ);
        return Keyset.ofIds(db, "offline_device", "device_ref", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> device(p, i));
    }

    private DeviceView activeFor(Principal p, UUID deviceRef, String action) {
        DeviceView d = device(p, deviceRef);
        if (!d.operatorSubject().equals(p.actor())) throw gate.reject(p, action, "offline_device", deviceRef.toString(), "offline_operations", "NOT_DEVICE_OPERATOR");
        if (!d.state().equals("ENROLLED")) throw gate.reject(p, action, "offline_device", deviceRef.toString(), "offline_operations", "DEVICE_NOT_ACTIVE");
        return d;
    }

    /** The smallest reference data an offline device needs, with a digest so the device can detect corruption. */
    @Transactional
    public ReferenceData referenceData(Principal p, UUID deviceRef) {
        gate.require(p, "OFFLINE_REFERENCE", SYNC);
        DeviceView d = activeFor(p, deviceRef, "OFFLINE_REFERENCE");
        UUID t = p.scope().tenantId();
        List<String> facilities = db.queryForList("select s.official_code from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)"
            + " and coalesce((select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.revision desc, e.seq desc limit 1),'')='ACTIVATED' order by 1", String.class, t);
        List<String> policies = db.queryForList("select distinct c.disease_code from case_policy c where c.tenant_id=? and exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED') order by 1", String.class, t);
        Instant generated = now();
        Duration life = Duration.ofDays(Settings.value(db, t, Setting.OFFLINE_BUNDLE_DAYS));
        Instant until = generated.plus(life).isBefore(d.expiresAt()) ? generated.plus(life) : d.expiresAt();
        String digest = hex(sha256(("F:" + String.join(",", facilities) + "|P:" + String.join(",", policies) + "|U:" + until.toEpochMilli()).getBytes(StandardCharsets.UTF_8)));
        audit.record(p, "OFFLINE_REFERENCE", "offline_device", deviceRef.toString(), "offline_operations", "DOWNLOADED");
        return new ReferenceData(deviceRef, generated, until, facilities, policies, digest);
    }

    // ------------------------------------------------------------------ synchronisation
    /** The exact text the device signs for one transaction. */
    public static String signingText(UUID deviceRef, Tx x) {
        return String.join("|", deviceRef.toString(), String.valueOf(x.localSeq()), x.subjectRef(), String.valueOf(x.baseVersion()), x.finality(), x.contentDigest(), String.valueOf(x.capturedAtMs()), x.hlc());
    }
    private boolean signatureValid(String publicKeyB64, UUID deviceRef, Tx x) {
        try {
            var key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)));
            Signature s = Signature.getInstance("Ed25519"); s.initVerify(key); s.update(signingText(deviceRef, x).getBytes(StandardCharsets.UTF_8));
            return s.verify(Base64.getDecoder().decode(x.signature()));
        } catch (Exception e) { return false; }
    }
    private int latestVersion(UUID tenant, String subject) { return db.queryForObject("select coalesce(max(version),0) from offline_subject_version where tenant_id=? and subject_ref=?", Integer.class, tenant, subject); }
    private void lock(String key) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, key); }

    private TxResult stored(Principal p, UUID device, long seq) {
        return db.queryForObject("select outcome,reason,applied_version,server_hlc from offline_tx where tenant_id=? and device_ref=? and local_seq=?",
            (rs, i) -> new TxResult(seq, rs.getString(1), rs.getString(2), (Integer) rs.getObject(3), rs.getString(4)), p.scope().tenantId(), device, seq);
    }

    @Transactional
    public BatchResult sync(Principal p, UUID deviceRef, List<Tx> batch) {
        gate.require(p, "OFFLINE_SYNC", SYNC);
        Check.required(deviceRef, "deviceRef");
        if (batch == null || batch.isEmpty() || batch.size() > MAX_BATCH) throw new IllegalArgumentException("Invalid batch");
        for (Tx x : batch) {
            if (x.localSeq() <= 0 || x.baseVersion() < 0) throw new IllegalArgumentException("Invalid transaction");
            Check.match(x.subjectRef(), Check.REF, "subjectRef"); Check.match(x.contentDigest(), DIGEST, "contentDigest"); Check.in(x.finality(), Set.of("DRAFT", "FINAL"), "finality"); Check.required(x.hlc(), "hlc"); Check.required(x.signature(), "signature");
        }
        UUID tenant = p.scope().tenantId();
        lock("offline-device:" + tenant + ":" + deviceRef);
        DeviceView d = activeFor(p, deviceRef, "OFFLINE_SYNC");
        String publicKey = db.queryForObject("select public_key from offline_device where tenant_id=? and device_ref=?", String.class, tenant, deviceRef);
        for (Tx x : batch) if (!signatureValid(publicKey, deviceRef, x)) throw gate.reject(p, "OFFLINE_SYNC", "offline_device", deviceRef.toString(), "offline_operations", "BAD_SIGNATURE"); // nothing from a batch with a bad signature is stored
        List<Tx> ordered = batch.stream().sorted(Comparator.comparingLong(Tx::localSeq)).toList();
        List<TxResult> results = new ArrayList<>();
        long last = db.queryForObject("select coalesce(max(local_seq),0) from offline_tx where tenant_id=? and device_ref=?", Long.class, tenant, deviceRef);
        int applied = 0, conflicts = 0, rejected = 0;
        long maxSkewMillis = Duration.ofHours(Settings.value(db, tenant, Setting.OFFLINE_CLOCK_SKEW_HOURS)).toMillis();
        for (Tx x : ordered) {
            var prior = db.query("select subject_ref,base_version,finality,content_digest,captured_at from offline_tx where tenant_id=? and device_ref=? and local_seq=?",
                (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant().toEpochMilli() }, tenant, deviceRef, x.localSeq());
            if (!prior.isEmpty()) { // retry or replay
                Object[] o = prior.getFirst();
                if (o[0].equals(x.subjectRef()) && o[1].equals(x.baseVersion()) && o[2].equals(x.finality()) && o[3].equals(x.contentDigest()) && o[4].equals(x.capturedAtMs())) { results.add(stored(p, deviceRef, x.localSeq())); continue; }
                throw gate.reject(p, "OFFLINE_SYNC", "offline_device", deviceRef.toString(), "offline_operations", "SEQ_REUSED");
            }
            if (x.localSeq() != last + 1) break; // a gap: stop here and report how far we got; the device resends from the gap
            lock("offline-subject:" + tenant + ":" + x.subjectRef());
            String outcome; String reason = null; Integer version = null; String serverHlc;
            HlcStamp stamp = HlcStamp.parse(x.hlc());
            if (!x.finality().equals("DRAFT")) { outcome = "REJECTED"; reason = "OFFLINE_FINAL_NOT_ALLOWED"; }
            else if (stamp == null || !stamp.nodeId().equals(d.keyId())) { outcome = "REJECTED"; reason = "BAD_STAMP"; }
            else if (!clock.withinSkew(stamp.physicalMs(), maxSkewMillis) || x.capturedAtMs() - wall.getAsLong() > maxSkewMillis) { outcome = "REJECTED"; reason = "CLOCK_SKEW"; }
            else if (x.capturedAtMs() > d.expiresAt().toEpochMilli()) { outcome = "REJECTED"; reason = "CAPTURED_AFTER_EXPIRY"; }
            else {
                int latest = latestVersion(tenant, x.subjectRef());
                if (x.baseVersion() > latest) { outcome = "REJECTED"; reason = "BASE_VERSION_UNKNOWN"; }
                else if (x.baseVersion() == latest) { outcome = "APPLIED"; version = latest + 1; }
                else outcome = "CONFLICT";
            }
            serverHlc = (outcome.equals("REJECTED") ? clock.next() : clock.receive(stamp.physicalMs(), stamp.logicalCounter())).format();
            db.update("insert into offline_tx(tenant_id,device_ref,local_seq,subject_ref,base_version,finality,content_digest,captured_at,device_hlc,server_hlc,outcome,reason,applied_version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                tenant, deviceRef, x.localSeq(), x.subjectRef(), x.baseVersion(), x.finality(), x.contentDigest(), Timestamp.from(Instant.ofEpochMilli(x.capturedAtMs())), x.hlc(), serverHlc, outcome, reason, version);
            if (version != null) db.update("insert into offline_subject_version(tenant_id,subject_ref,version,content_digest,device_ref,local_seq,via) values (?,?,?,?,?,?,'SYNC')", tenant, x.subjectRef(), version, x.contentDigest(), deviceRef, x.localSeq());
            last = x.localSeq();
            results.add(new TxResult(x.localSeq(), outcome, reason, version, serverHlc));
            if (outcome.equals("APPLIED")) applied++; else if (outcome.equals("CONFLICT")) conflicts++; else rejected++;
        }
        audit.record(p, "OFFLINE_SYNC", "offline_device", deviceRef.toString(), "offline_operations", "applied=" + applied + ",conflicts=" + conflicts + ",rejected=" + rejected);
        return new BatchResult(deviceRef, results, last);
    }

    // ------------------------------------------------------------------ review
    @Transactional(readOnly = true)
    public List<TxView> transactions(Principal p, UUID deviceRef) { return Keyset.all((c, n) -> transactionsPage(p, deviceRef, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<TxView> transactionsPage(Principal p, UUID deviceRef, String cursor, Integer limit) {
        gate.require(p, "OFFLINE_TRANSACTIONS", READ);
        device(p, deviceRef);
        Long after = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        var rows = db.query("select t.local_seq,t.subject_ref,t.base_version,t.finality,t.captured_at,t.device_hlc,t.server_hlc,t.outcome,t.reason,t.applied_version,t.received_at,"
            + "(select c.decision from offline_conflict_event c where c.tenant_id=t.tenant_id and c.device_ref=t.device_ref and c.local_seq=t.local_seq) as res from offline_tx t where t.tenant_id=? and t.device_ref=? and (?::bigint is null or t.local_seq<?) order by t.local_seq desc limit ?",
            (rs, i) -> new TxView(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), (Integer) rs.getObject(10), rs.getTimestamp(11).toInstant(), rs.getString("res")),
            p.scope().tenantId(), deviceRef, after, after, size + 1);
        return Keyset.seqPage(rows, size, TxView::localSeq);
    }

    /** Resolves a conflict by a person, never by clock order. The person is not the device operator who made the edit. */
    @Transactional
    public TxView resolve(Principal p, UUID deviceRef, long localSeq, String decision, String rationaleRef) {
        gate.require(p, "OFFLINE_RESOLVE", RESOLVE);
        Check.in(decision, Set.of("ACCEPT_DEVICE", "KEEP_SERVER"), "decision"); Check.match(rationaleRef, Check.REF, "rationaleRef");
        DeviceView d = device(p, deviceRef);
        UUID tenant = p.scope().tenantId();
        lock("offline-device:" + tenant + ":" + deviceRef);
        var tx = db.query("select subject_ref,content_digest,outcome from offline_tx where tenant_id=? and device_ref=? and local_seq=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) }, tenant, deviceRef, localSeq);
        if (tx.isEmpty()) throw new FoundationExceptions.Missing();
        if (!tx.getFirst()[2].equals("CONFLICT")) throw new FoundationExceptions.Conflict("NOT_A_CONFLICT");
        var done = db.queryForList("select decision from offline_conflict_event where tenant_id=? and device_ref=? and local_seq=?", String.class, tenant, deviceRef, localSeq);
        if (!done.isEmpty()) { if (done.getFirst().equals(decision)) return view(p, deviceRef, localSeq); throw new FoundationExceptions.Conflict("INVALID_STATE_" + done.getFirst()); }
        if (d.operatorSubject().equals(p.actor())) throw gate.reject(p, "OFFLINE_RESOLVE", "offline_device", deviceRef.toString(), "offline_operations", "SELF_RESOLVE");
        lock("offline-subject:" + tenant + ":" + tx.getFirst()[0]);
        db.update("insert into offline_conflict_event(tenant_id,device_ref,local_seq,decision,rationale_ref,actor) values (?,?,?,?,?,?)", tenant, deviceRef, localSeq, decision, rationaleRef, p.actor());
        if (decision.equals("ACCEPT_DEVICE")) db.update("insert into offline_subject_version(tenant_id,subject_ref,version,content_digest,device_ref,local_seq,via) values (?,?,?,?,?,?,'RESOLUTION')", tenant, tx.getFirst()[0], latestVersion(tenant, tx.getFirst()[0]) + 1, tx.getFirst()[1], deviceRef, localSeq);
        audit.record(p, "OFFLINE_RESOLVE", "offline_device", deviceRef.toString(), "offline_operations", decision);
        return view(p, deviceRef, localSeq);
    }
    private TxView view(Principal p, UUID deviceRef, long seq) { return transactions(p, deviceRef).stream().filter(t -> t.localSeq() == seq).findFirst().orElseThrow(); }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "OFFLINE_REPORT", READ);
        UUID t = p.scope().tenantId();
        Map<String, Long> states = new TreeMap<>();
        List<UUID> rejectedDevices = new ArrayList<>();
        long wipe = 0;
        String each = "(select d.device_ref,d.created_at,case when " + STATE + "='ENROLLED' and d.expires_at<=? then 'EXPIRED' else " + STATE + " end as st from offline_device d where d.tenant_id=?) x";
        java.sql.Timestamp now = java.sql.Timestamp.from(now());
        db.query("select x.st,count(*) from " + each + " group by x.st", (org.springframework.jdbc.core.RowCallbackHandler) rs -> states.put(rs.getString(1), rs.getLong(2)), now, t);
        wipe = states.getOrDefault("REVOKED", 0L);
        // The counts above cover every device; the links lead to the newest ones only, so the report stays readable however many devices were withdrawn.
        rejectedDevices.addAll(db.query("select x.device_ref from " + each + " where x.st in ('REVOKED','WIPE_CONFIRMED','EXPIRED') order by x.created_at desc,x.device_ref limit " + MAX_DEVICE_LINKS, (rs, n) -> rs.getObject(1, UUID.class), now, t));
        Map<String, Long> rejected = new TreeMap<>();
        for (var row : db.queryForList("select reason, count(*) as n from offline_tx where tenant_id=? and outcome='REJECTED' group by reason", t)) rejected.put((String) row.get("reason"), ((Number) row.get("n")).longValue());
        long total = db.queryForObject("select count(*) from offline_tx where tenant_id=?", Long.class, t);
        long applied = db.queryForObject("select count(*) from offline_tx where tenant_id=? and outcome='APPLIED'", Long.class, t);
        long open = db.queryForObject("select count(*) from offline_tx x where x.tenant_id=? and x.outcome='CONFLICT' and not exists(select 1 from offline_conflict_event c where c.tenant_id=x.tenant_id and c.device_ref=x.device_ref and c.local_seq=x.local_seq)", Long.class, t);
        Double age = db.queryForObject("select max(extract(epoch from (received_at - captured_at))) from offline_tx where tenant_id=? and outcome<>'REJECTED'", Double.class, t);
        return new Report(states, wipe, total, applied, open, rejected, age == null ? 0 : Math.max(0, age.longValue()), rejectedDevices);
    }
}
