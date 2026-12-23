package com.opeshealth.medisentria.portal;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-15 developer portal. Invariants: no live credential from self-sign-up (a live client needs a passed conformance run, a certificate fingerprint and approval by
 * someone other than the requester, with step-up); sandbox clients get only sandbox scopes and cannot reach live data; scopes are minimal and from a fixed list; a secret is
 * shown once and only its hash is kept; rotation issues a new credential and revokes the old on request; revoked clients and credentials are refused on verification.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PortalService {
    static final Set<String> PURPOSE = Set.of("api_access");
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("partner_developer", "integration_admin"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("integration_admin"), PURPOSE, true);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("api_gateway"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("partner_developer", "integration_admin"), PURPOSE, false);
    static final Set<String> SANDBOX_SCOPES = Set.of("sandbox.read", "sandbox.write");
    static final Set<String> LIVE_SCOPES = Set.of("exchange.send", "exchange.receive", "report.read");
    static final Pattern FINGERPRINT = Pattern.compile("[0-9a-f]{64}");
    static final SecureRandom RANDOM = new SecureRandom();

    public record ClientView(UUID clientId, String name, String environment, String contractVersion, String certFingerprint, int rateLimitPerMinute, List<String> scopes, String state, String requestedBy, int activeCredentials, boolean conformancePassed,
                             String agreementRef, java.time.LocalDate agreementEnds, String facilityCode, Boolean facilityActive) {
        /** A system that sends for no facility is not held back; one that does needs its facility open and licensed. */
        boolean facilityInForce() { return facilityActive == null || facilityActive; }
        /** In force through its last day, on the country's clock. */
        boolean agreementInForce() { return agreementEnds != null && !agreementEnds.isBefore(java.time.LocalDate.now()); }
    }
    public record Issued(UUID credentialId, UUID clientId, String secret, String note) {}
    public record Verification(boolean allowed, String environment, List<String> scopes, int rateLimitPerMinute) {}
    public record Report(Map<String, Long> clientsByState, Map<String, Long> liveReadiness, Map<String, Long> usageByOutcome) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public PortalService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    static String sha256(String s) { try { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); return b.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }

    private static final String STATE = "coalesce((select e.state from api_client_event e where e.tenant_id=c.tenant_id and e.client_id=c.client_id and e.state in ('APPROVED','REJECTED','REVOKED') order by e.seq desc limit 1),'PENDING')";

    private ClientView client(Principal p, UUID id) {
        var r = db.query("select c.client_name,c.environment,c.contract_version,c.cert_fingerprint,c.rate_limit_per_minute,c.requested_by," + STATE + " as st,"
            + "(select count(*) from api_credential k where k.tenant_id=c.tenant_id and k.client_id=c.client_id and not exists(select 1 from api_credential_event e where e.tenant_id=k.tenant_id and e.credential_id=k.credential_id)) as active,"
            + "coalesce((select e.state='CONFORMANCE_PASSED' from api_client_event e where e.tenant_id=c.tenant_id and e.client_id=c.client_id and e.state in ('CONFORMANCE_PASSED','CONFORMANCE_FAILED') order by e.seq desc limit 1),false) as conf "
            + "from api_client c where c.tenant_id=? and c.client_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6), rs.getString("st"), rs.getInt("active"), rs.getBoolean("conf") }, p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        List<String> scopes = db.queryForList("select scope from api_client_scope where tenant_id=? and client_id=? order by scope", String.class, p.scope().tenantId(), id);
        var agreement = db.query("select agreement_ref,valid_to from api_client_agreement where tenant_id=? and client_id=? order by seq desc limit 1",
            (rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, java.time.LocalDate.class) }, p.scope().tenantId(), id);
        var facility = db.query("select s.official_code," + FACILITY_IN_FORCE + " from api_client_facility f join facility_submission s on s.tenant_id=f.tenant_id and s.facility_ref=f.facility_ref where f.tenant_id=? and f.client_id=? and " + LATEST,
            (rs, i) -> new Object[] { rs.getString(1), rs.getBoolean(2) }, p.scope().tenantId(), id);
        String env = (String) o[1]; String st = (String) o[6];
        if (env.equals("SANDBOX") && st.equals("PENDING")) st = "SANDBOX_ACTIVE"; // sandbox needs no approval: synthetic data only
        return new ClientView(id, (String) o[0], env, (String) o[2], (String) o[3], (Integer) o[4], scopes, st, (String) o[5], (Integer) o[7], (Boolean) o[8],
            agreement.isEmpty() ? null : (String) agreement.getFirst()[0], agreement.isEmpty() ? null : (java.time.LocalDate) agreement.getFirst()[1],
            facility.isEmpty() ? null : (String) facility.getFirst()[0], facility.isEmpty() ? null : (Boolean) facility.getFirst()[1]);
    }
    private static final String FACILITY_IN_FORCE = "(s.licence_expiry>=current_date and " + com.opeshealth.medisentria.reporting.PerformanceService.FAC_ACTIVE + ")";
    private static final String LATEST = "s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)";

    @Transactional
    public ClientView register(Principal p, UUID id, String name, String environment, String contractVersion, String certFingerprint, int rateLimit, List<String> scopes) { return register(p, id, name, environment, contractVersion, certFingerprint, rateLimit, scopes, null); }
    /** {@code facilityCode}: the official code of the registered facility the system sends for; null for a partner that is not a facility. */
    @Transactional
    public ClientView register(Principal p, UUID id, String name, String environment, String contractVersion, String certFingerprint, int rateLimit, List<String> scopes, String facilityCode) {
        gate.require(p, "PORTAL_REGISTER", REGISTER);
        Check.required(id, "clientId"); Check.text(name, 120, "name"); Check.in(environment, Set.of("SANDBOX", "LIVE"), "environment"); Check.in(contractVersion, Set.of("v1"), "contractVersion");
        if (scopes == null || scopes.isEmpty() || scopes.size() > 10 || rateLimit < 1 || rateLimit > 6000) throw new IllegalArgumentException("Invalid client");
        Set<String> allowed = environment.equals("SANDBOX") ? SANDBOX_SCOPES : LIVE_SCOPES;
        List<String> sorted = new ArrayList<>(new TreeSet<>(scopes));
        var prior = db.query("select client_name,environment from api_client where tenant_id=? and client_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), id);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(name) && prior.getFirst()[1].equals(environment) && client(p, id).scopes().equals(sorted) && Objects.equals(client(p, id).facilityCode(), facilityCode)) return client(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!allowed.containsAll(sorted)) throw gate.reject(p, "PORTAL_REGISTER", "api_client", id.toString(), "api_access", environment.equals("SANDBOX") ? "SCOPE_NOT_FOR_SANDBOX" : "SCOPE_NOT_ALLOWED_LIVE");
        if (environment.equals("LIVE")) { if (certFingerprint == null || !FINGERPRINT.matcher(certFingerprint).matches()) throw gate.reject(p, "PORTAL_REGISTER", "api_client", id.toString(), "api_access", "CERT_FINGERPRINT_REQUIRED"); }
        else certFingerprint = null;
        UUID facility = null;
        if (facilityCode != null) {
            Check.text(facilityCode, 80, "facilityCode");
            var found = db.query("select s.facility_ref," + FACILITY_IN_FORCE + " from facility_submission s where s.tenant_id=? and s.official_code=? and " + LATEST, (rs, i) -> rs.getBoolean(2) ? rs.getObject(1, UUID.class) : null, p.scope().tenantId(), facilityCode);
            // The same answer for a code that is unknown and one that is not open: a partner cannot probe the register.
            facility = found.stream().filter(Objects::nonNull).findFirst().orElseThrow(() -> gate.reject(p, "PORTAL_REGISTER", "api_client", id.toString(), "api_access", "FACILITY_NOT_ACTIVE"));
        }
        db.update("insert into api_client(tenant_id,client_id,client_name,environment,contract_version,cert_fingerprint,rate_limit_per_minute,requested_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), id, name, environment, contractVersion, certFingerprint, rateLimit, p.actor());
        if (facility != null) db.update("insert into api_client_facility(tenant_id,client_id,facility_ref,actor) values (?,?,?,?)", p.scope().tenantId(), id, facility, p.actor());
        for (String s : sorted) db.update("insert into api_client_scope(tenant_id,client_id,scope) values (?,?,?)", p.scope().tenantId(), id, s);
        audit.record(p, "PORTAL_REGISTER", "api_client", id.toString(), "api_access", environment);
        return client(p, id);
    }

    /** The result of the conformance run against the sandbox. A live client needs the latest result to be a pass. */
    @Transactional
    public ClientView recordConformance(Principal p, UUID id, boolean passed, String suiteRef) {
        gate.require(p, "PORTAL_CONFORMANCE", DECIDE);
        Check.match(suiteRef, Check.REF, "suiteRef");
        ClientView c = client(p, id);
        if (c.conformancePassed() == passed) return c;
        db.update("insert into api_client_event(tenant_id,client_id,state,reference,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, passed ? "CONFORMANCE_PASSED" : "CONFORMANCE_FAILED", suiteRef, p.actor());
        audit.record(p, "PORTAL_CONFORMANCE", "api_client", id.toString(), "api_access", passed ? "PASSED" : "FAILED");
        return client(p, id);
    }

    @Transactional
    public ClientView decide(Principal p, UUID id, String decision, String approvalRef) { return decide(p, id, decision, approvalRef, null, null); }
    /** Approving live access names the signed agreement and its last day. */
    @Transactional
    public ClientView decide(Principal p, UUID id, String decision, String approvalRef, String agreementRef, java.time.LocalDate agreementEnds) {
        gate.require(p, "PORTAL_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT", "REVOKE"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        ClientView c = client(p, id);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "REVOKED"; };
        if (c.state().equals(target)) return c;
        boolean ok = decision.equals("REVOKE") ? Set.of("APPROVED", "SANDBOX_ACTIVE").contains(c.state()) : c.state().equals("PENDING");
        if (!ok) throw new FoundationExceptions.Conflict("INVALID_STATE_" + c.state());
        if (decision.equals("APPROVE")) {
            if (c.environment().equals("SANDBOX")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + c.state());
            if (p.actor().equals(c.requestedBy())) throw gate.reject(p, "PORTAL_DECIDE", "api_client", id.toString(), "api_access", "SELF_APPROVAL_OF_CLIENT");
            if (!c.conformancePassed()) throw gate.reject(p, "PORTAL_DECIDE", "api_client", id.toString(), "api_access", "CONFORMANCE_NOT_PASSED");
            if (!c.facilityInForce()) throw gate.reject(p, "PORTAL_DECIDE", "api_client", id.toString(), "api_access", "FACILITY_NOT_ACTIVE");
            agreement(p, "PORTAL_DECIDE", id, agreementRef, agreementEnds);
        }
        db.update("insert into api_client_event(tenant_id,client_id,state,reference,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "PORTAL_DECIDE", "api_client", id.toString(), "api_access", target);
        return client(p, id);
    }

    private void agreement(Principal p, String action, UUID id, String ref, java.time.LocalDate ends) {
        if (ref == null || ref.isBlank() || ends == null) throw gate.reject(p, action, "api_client", id.toString(), "api_access", "AGREEMENT_REQUIRED");
        Check.match(ref, Check.REF, "agreementRef");
        if (ends.isBefore(java.time.LocalDate.now())) throw gate.reject(p, action, "api_client", id.toString(), "api_access", "AGREEMENT_ENDED");
        db.update("insert into api_client_agreement(tenant_id,client_id,agreement_ref,valid_to,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, ref, java.sql.Date.valueOf(ends), p.actor());
    }

    /** Records a renewed agreement for approved live access; never by the person who asked for the access. */
    @Transactional
    public ClientView renewAgreement(Principal p, UUID id, String agreementRef, java.time.LocalDate agreementEnds) {
        gate.require(p, "PORTAL_AGREEMENT", DECIDE);
        ClientView c = client(p, id);
        if (!c.environment().equals("LIVE") || !c.state().equals("APPROVED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + c.state());
        if (p.actor().equals(c.requestedBy())) throw gate.reject(p, "PORTAL_AGREEMENT", "api_client", id.toString(), "api_access", "SELF_APPROVAL_OF_CLIENT");
        if (agreementRef != null && agreementRef.equals(c.agreementRef()) && Objects.equals(agreementEnds, c.agreementEnds())) return c;
        agreement(p, "PORTAL_AGREEMENT", id, agreementRef, agreementEnds);
        audit.record(p, "PORTAL_AGREEMENT", "api_client", id.toString(), "api_access", "RENEWED");
        return client(p, id);
    }

    /** Issues a credential. The secret is returned once and never stored or shown again. A live client must be approved first. */
    @Transactional
    public Issued issue(Principal p, UUID clientId, UUID credentialId) {
        gate.require(p, "PORTAL_ISSUE", REGISTER);
        Check.required(credentialId, "credentialId");
        ClientView c = client(p, clientId);
        var prior = db.queryForList("select client_id from api_credential where tenant_id=? and credential_id=?", UUID.class, p.scope().tenantId(), credentialId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(clientId)) return new Issued(credentialId, clientId, null, "ALREADY_ISSUED_SECRET_NOT_SHOWN_AGAIN"); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        boolean usable = c.environment().equals("SANDBOX") ? c.state().equals("SANDBOX_ACTIVE") : c.state().equals("APPROVED");
        if (!usable) throw gate.reject(p, "PORTAL_ISSUE", "api_client", clientId.toString(), "api_access", c.environment().equals("LIVE") ? "LIVE_CLIENT_NOT_APPROVED" : "CLIENT_NOT_ACTIVE");
        byte[] raw = new byte[32]; RANDOM.nextBytes(raw);
        String secret = (c.environment().equals("SANDBOX") ? "mss_" : "msl_") + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        db.update("insert into api_credential(tenant_id,credential_id,client_id,secret_hash,issued_by) values (?,?,?,?,?)", p.scope().tenantId(), credentialId, clientId, sha256(secret), p.actor());
        audit.record(p, "PORTAL_ISSUE", "api_client", clientId.toString(), "api_access", "ISSUED");
        return new Issued(credentialId, clientId, secret, "SHOWN_ONCE");
    }

    @Transactional
    public ClientView revokeCredential(Principal p, UUID credentialId, String reference) {
        gate.require(p, "PORTAL_REVOKE_CREDENTIAL", DECIDE);
        Check.match(reference, Check.REF, "reference");
        var r = db.queryForList("select client_id from api_credential where tenant_id=? and credential_id=?", UUID.class, p.scope().tenantId(), credentialId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        if (db.queryForList("select 1 from api_credential_event where tenant_id=? and credential_id=?", Integer.class, p.scope().tenantId(), credentialId).isEmpty())
            db.update("insert into api_credential_event(tenant_id,credential_id,state,reference,actor) values (?,?,'REVOKED',?,?)", p.scope().tenantId(), credentialId, reference, p.actor());
        audit.record(p, "PORTAL_REVOKE_CREDENTIAL", "api_client", r.getFirst().toString(), "api_access", "REVOKED");
        return client(p, r.getFirst());
    }

    /** Called by the API gateway for each request. Constant-time on the hash, records usage, refuses revoked or unapproved clients. */
    @Transactional
    public Verification verify(Principal p, UUID clientId, String secret) {
        gate.require(p, "PORTAL_VERIFY", VERIFY);
        Check.required(clientId, "clientId"); Check.required(secret, "secret");
        UUID t = p.scope().tenantId();
        var rows = db.query("select c.environment,c.rate_limit_per_minute from api_client c where c.tenant_id=? and c.client_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2) }, t, clientId);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        ClientView c = client(p, clientId);
        String hash = sha256(secret);
        var cred = db.queryForList("select k.credential_id from api_credential k where k.tenant_id=? and k.client_id=? and k.secret_hash=? and not exists(select 1 from api_credential_event e where e.tenant_id=k.tenant_id and e.credential_id=k.credential_id)", UUID.class, t, clientId, hash);
        boolean clientOk = c.environment().equals("SANDBOX") ? c.state().equals("SANDBOX_ACTIVE") : c.state().equals("APPROVED") && c.agreementInForce() && c.facilityInForce();
        boolean ok = !cred.isEmpty() && clientOk;
        String outcome = ok ? "ALLOWED" : cred.isEmpty() ? "BAD_SECRET" : "CLIENT_NOT_ACTIVE";
        db.update("insert into api_usage(tenant_id,client_id,outcome) values (?,?,?)", t, clientId, outcome);
        return new Verification(ok, c.environment(), ok ? c.scopes() : List.of(), ok ? c.rateLimitPerMinute() : 0);
    }

    @Transactional(readOnly = true)
    public ClientView detail(Principal p, UUID id) { gate.require(p, "PORTAL_READ", READ); return client(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<ClientView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ClientView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "PORTAL_LIST", READ);
        return Keyset.ofIds(db, "api_client", "client_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> client(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "PORTAL_REPORT", READ);
        Map<String, Long> states = new TreeMap<>(), readiness = new TreeMap<>(), usage = new TreeMap<>();
        db.query("select x.environment,x.st,x.conf,count(*) from (select c.environment," + STATE + " as st,coalesce((select e.state='CONFORMANCE_PASSED' from api_client_event e where e.tenant_id=c.tenant_id and e.client_id=c.client_id"
            + " and e.state in ('CONFORMANCE_PASSED','CONFORMANCE_FAILED') order by e.seq desc limit 1),false) as conf from api_client c where c.tenant_id=?) x group by 1,2,3", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                String env = rs.getString(1), st = rs.getString(2); long n = rs.getLong(4);
                if (env.equals("SANDBOX") && st.equals("PENDING")) st = "SANDBOX_ACTIVE"; // as for a single client: a sandbox needs no approval
                states.merge(env + " " + st, n, Long::sum);
                if (env.equals("LIVE")) readiness.merge(st.equals("APPROVED") ? "APPROVED" : rs.getBoolean(3) ? "CONFORMANT_AWAITING_APPROVAL" : "NOT_CONFORMANT", n, Long::sum);
            }, p.scope().tenantId());
        for (var r : db.queryForList("select outcome,count(*) as n from api_usage where tenant_id=? group by outcome", p.scope().tenantId())) usage.put((String) r.get("outcome"), ((Number) r.get("n")).longValue());
        return new Report(states, readiness, usage);
    }
}
