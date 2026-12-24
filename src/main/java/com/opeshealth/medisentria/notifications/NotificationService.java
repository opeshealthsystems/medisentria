package com.opeshealth.medisentria.notifications;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-12 notifications. Invariants: only an approved template is sent, approved by someone other than its proposer; a public-class template may use
 * only public-safe placeholders and a secure-class template goes only to the in-app channel, so no diagnosis or claim detail reaches a public SMS;
 * channel consent is checked at queue time and again at send time; a retry with the same attempt id never sends twice; "sent" and "delivered" are not
 * "acknowledged"; and an unacknowledged message past its deadline is escalated by a person. The transport here is a labelled TEST route.
 * Consent here is a local channel preference with an evidence reference; the legal consent authority remains OHN (CORE-08).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NotificationService {
    static final Set<String> PURPOSE = Set.of("communication");
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("notification_admin"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("communications_reviewer"), PURPOSE, true);
    public static final Gate.Requirement OPERATE = Gate.Requirement.of(Set.of("notification_admin"), PURPOSE, false);
    public static final Gate.Requirement ACK = Gate.Requirement.of(Set.of("assigned_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("notification_admin", "communications_reviewer"), PURPOSE, false);

    static final Set<String> PUBLIC_PLACEHOLDERS = Set.of("facility", "date", "reference", "action");
    static final Set<String> CHANNELS = Set.of("SMS", "EMAIL", "IN_APP");
    static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]{1,30})}");
    static final Pattern PARAM_VALUE = Pattern.compile("[A-Za-z0-9 _.:/#-]{1,60}");
    static final int MAX_ATTEMPTS = 3;

    public record TemplateView(UUID templateId, String templateKey, int version, String channelClass, String bodyEn, String bodyFr, String state, String proposedBy) {}
    public record AttemptView(UUID attemptId, int httpStatus, Instant occurredAt) {}
    public record MessageView(UUID messageId, UUID templateId, String recipientRef, String channel, Instant expiresAt, Instant ackBy, String state, String detail, Map<String, String> params, List<AttemptView> attempts, String body) {}
    public record Report(Map<String, Long> byState, long deliveryFailures, long acknowledgedOnTime, long acknowledgedLate, long overdueUnacknowledged) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final List<NotificationTransport> transports;
    public NotificationService(JdbcTemplate db, Gate gate, AuditService audit, List<NotificationTransport> transports) { this.db = db; this.gate = gate; this.audit = audit; this.transports = transports; }

    // ------------------------------------------------------------------ templates
    private static final String T_STATE = "coalesce((select e.state from nt_template_event e where e.tenant_id=t.tenant_id and e.template_id=t.template_id order by e.seq desc limit 1),'PROPOSED')";
    private static Set<String> placeholders(String body) { Set<String> s = new TreeSet<>(); Matcher m = PLACEHOLDER.matcher(body); while (m.find()) s.add(m.group(1)); return s; }

    private TemplateView template(Principal p, UUID id) {
        var r = db.query("select t.template_key,t.version,t.channel_class,t.body_en,t.body_fr,t.proposed_by," + T_STATE + " as st from nt_template t where t.tenant_id=? and t.template_id=?",
            (rs, i) -> new TemplateView(id, rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString("st"), rs.getString(6)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public TemplateView proposeTemplate(Principal p, UUID id, String key, int version, String channelClass, String bodyEn, String bodyFr) {
        gate.require(p, "NOTIFICATION_TEMPLATE_PROPOSE", PROPOSE);
        Check.required(id, "templateId"); Check.match(key, Check.CODE, "templateKey"); Check.in(channelClass, Set.of("PUBLIC", "SECURE"), "channelClass"); Check.text(bodyEn, 480, "bodyEn"); Check.text(bodyFr, 480, "bodyFr");
        if (version < 1 || version > 1000) throw new IllegalArgumentException("Invalid version");
        var prior = db.query("select template_key,version,channel_class,body_en,body_fr from nt_template where tenant_id=? and template_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5) }, p.scope().tenantId(), id);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(key) && o[1].equals(version) && o[2].equals(channelClass) && o[3].equals(bodyEn) && o[4].equals(bodyFr)) return template(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!placeholders(bodyEn).equals(placeholders(bodyFr))) throw gate.reject(p, "NOTIFICATION_TEMPLATE_PROPOSE", "nt_template", id.toString(), "communication", "PLACEHOLDERS_DIFFER");
        if (channelClass.equals("PUBLIC") && !PUBLIC_PLACEHOLDERS.containsAll(placeholders(bodyEn))) throw gate.reject(p, "NOTIFICATION_TEMPLATE_PROPOSE", "nt_template", id.toString(), "communication", "SENSITIVE_PLACEHOLDER_IN_PUBLIC_TEMPLATE");
        if (!db.queryForList("select 1 from nt_template where tenant_id=? and template_key=? and version=?", Integer.class, p.scope().tenantId(), key, version).isEmpty()) throw new FoundationExceptions.Conflict("TEMPLATE_VERSION_EXISTS");
        db.update("insert into nt_template(tenant_id,template_id,template_key,version,channel_class,body_en,body_fr,proposed_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), id, key, version, channelClass, bodyEn, bodyFr, p.actor());
        audit.record(p, "NOTIFICATION_TEMPLATE_PROPOSE", "nt_template", id.toString(), "communication", "PROPOSED");
        return template(p, id);
    }

    @Transactional
    public TemplateView decideTemplate(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "NOTIFICATION_TEMPLATE_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        TemplateView t = template(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (t.state().equals(target)) return t;
        if (!t.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + t.state());
        if (p.actor().equals(t.proposedBy())) throw gate.reject(p, "NOTIFICATION_TEMPLATE_DECIDE", "nt_template", id.toString(), "communication", "SELF_REVIEW_TEMPLATE");
        db.update("insert into nt_template_event(tenant_id,template_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "NOTIFICATION_TEMPLATE_DECIDE", "nt_template", id.toString(), "communication", target);
        return template(p, id);
    }

    /** Every row, read page by page (reports and in-process callers); the web reads templatesPage. */
    @Transactional(readOnly = true)
    public List<TemplateView> templates(Principal p) { return Keyset.all((c, n) -> templatesPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<TemplateView> templatesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "NOTIFICATION_TEMPLATE_LIST", READ);
        return Keyset.ofIds(db, "nt_template", "template_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> template(p, i));
    }

    // ------------------------------------------------------------------ consent
    private boolean consented(UUID tenant, String recipient, String channel) {
        var s = db.queryForList("select state from nt_consent_event where tenant_id=? and recipient_ref=? and channel=? order by seq desc limit 1", String.class, tenant, recipient, channel);
        return !s.isEmpty() && s.getFirst().equals("GRANTED");
    }

    @Transactional
    public void recordConsent(Principal p, String recipient, String channel, String state, String evidenceRef) {
        gate.require(p, "NOTIFICATION_CONSENT", OPERATE);
        Check.match(recipient, Check.OPAQUE, "recipientRef"); Check.in(channel, CHANNELS, "channel"); Check.in(state, Set.of("GRANTED", "WITHDRAWN"), "state"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        var last = db.queryForList("select state from nt_consent_event where tenant_id=? and recipient_ref=? and channel=? order by seq desc limit 1", String.class, p.scope().tenantId(), recipient, channel);
        if (!last.isEmpty() && last.getFirst().equals(state)) return;
        db.update("insert into nt_consent_event(tenant_id,recipient_ref,channel,state,evidence_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), recipient, channel, state, evidenceRef, p.actor());
        audit.record(p, "NOTIFICATION_CONSENT", "nt_consent", recipient, "communication", state);
    }

    // ------------------------------------------------------------------ messages
    private static final String M_STATE = "coalesce((select e.state from nt_event e where e.tenant_id=m.tenant_id and e.message_id=m.message_id order by e.seq desc limit 1),'QUEUED')";

    private static String render(String body, Map<String, String> params) { String out = body; for (var e : params.entrySet()) out = out.replace("{" + e.getKey() + "}", e.getValue()); return out; }

    private MessageView message(Principal p, UUID id, String lang) {
        var h = db.query("select m.template_id,m.recipient_ref,m.channel,m.expires_at,m.ack_by," + M_STATE + " as st,(select e.detail from nt_event e where e.tenant_id=m.tenant_id and e.message_id=m.message_id order by e.seq desc limit 1) as det from nt_message m where m.tenant_id=? and m.message_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(), rs.getString("st"), rs.getString("det") }, p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = h.getFirst();
        Map<String, String> params = new TreeMap<>();
        db.query("select name,value from nt_message_param where tenant_id=? and message_id=?", (rs, i) -> { params.put(rs.getString(1), rs.getString(2)); return null; }, p.scope().tenantId(), id);
        TemplateView t = template(p, (UUID) r[0]);
        List<AttemptView> attempts = db.query("select attempt_id,http_status,occurred_at from nt_attempt where tenant_id=? and message_id=? order by occurred_at", (rs, i) -> new AttemptView(rs.getObject(1, UUID.class), rs.getInt(2), rs.getTimestamp(3).toInstant()), p.scope().tenantId(), id);
        return new MessageView(id, (UUID) r[0], (String) r[1], (String) r[2], (Instant) r[3], (Instant) r[4], (String) r[5], (String) r[6], params, attempts, render("fr".equals(lang) ? t.bodyFr() : t.bodyEn(), params));
    }

    @Transactional
    public MessageView queue(Principal p, UUID messageId, UUID templateId, String recipient, String address, String channel, Instant expiresAt, Instant ackBy, Map<String, String> params) {
        gate.require(p, "NOTIFICATION_QUEUE", OPERATE);
        Check.required(messageId, "messageId"); Check.required(templateId, "templateId"); Check.match(recipient, Check.OPAQUE, "recipientRef"); Check.match(address, Check.REF, "address"); Check.in(channel, CHANNELS, "channel"); Check.required(expiresAt, "expiresAt");
        if (params == null) params = Map.of();
        for (var e : params.entrySet()) { Check.match(e.getKey(), Pattern.compile("[a-z_]{1,30}"), "param"); Check.match(e.getValue(), PARAM_VALUE, "paramValue"); }
        var prior = db.query("select template_id,recipient_ref,channel,address from nt_message where tenant_id=? and message_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4) }, p.scope().tenantId(), messageId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(templateId) && o[1].equals(recipient) && o[2].equals(channel) && o[3].equals(address)) return message(p, messageId, "en"); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        TemplateView t = template(p, templateId);
        String res = messageId.toString();
        if (!t.state().equals("APPROVED")) throw gate.reject(p, "NOTIFICATION_QUEUE", "nt_message", res, "communication", "TEMPLATE_NOT_APPROVED");
        if (t.channelClass().equals("SECURE") && !channel.equals("IN_APP")) throw gate.reject(p, "NOTIFICATION_QUEUE", "nt_message", res, "communication", "SECURE_TEMPLATE_ON_PUBLIC_CHANNEL");
        if (!placeholders(t.bodyEn()).equals(params.keySet())) throw gate.reject(p, "NOTIFICATION_QUEUE", "nt_message", res, "communication", "PARAMS_DO_NOT_MATCH_TEMPLATE");
        if (!consented(p.scope().tenantId(), recipient, channel)) throw gate.reject(p, "NOTIFICATION_QUEUE", "nt_message", res, "communication", "NO_CHANNEL_CONSENT");
        if (!expiresAt.isAfter(Instant.now())) throw new IllegalArgumentException("Invalid expiresAt");
        db.update("insert into nt_message(tenant_id,message_id,template_id,recipient_ref,address,channel,expires_at,ack_by,created_by) values (?,?,?,?,?,?,?,?,?)", p.scope().tenantId(), messageId, templateId, recipient, address, channel, Timestamp.from(expiresAt), ackBy == null ? null : Timestamp.from(ackBy), p.actor());
        for (var e : params.entrySet()) db.update("insert into nt_message_param(tenant_id,message_id,name,value) values (?,?,?,?)", p.scope().tenantId(), messageId, e.getKey(), e.getValue());
        audit.record(p, "NOTIFICATION_QUEUE", "nt_message", res, "communication", "QUEUED");
        return message(p, messageId, "en");
    }

    private void event(Principal p, UUID id, String state, String detail) { db.update("insert into nt_event(tenant_id,message_id,state,detail,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, state, detail, p.actor()); }

    /** One delivery attempt. The same attempt id returns the earlier outcome; a message already sent is never sent again. */
    @Transactional
    public MessageView dispatch(Principal p, UUID messageId, UUID attemptId) {
        gate.require(p, "NOTIFICATION_DISPATCH", OPERATE);
        Check.required(attemptId, "attemptId");
        UUID tenant = p.scope().tenantId();
        MessageView m = message(p, messageId, "en");
        var prior = db.queryForList("select message_id from nt_attempt where tenant_id=? and attempt_id=?", UUID.class, tenant, attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(messageId)) return m; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Set.of("SENT", "DELIVERED", "ACKNOWLEDGED", "ESCALATED", "EXPIRED", "FAILED_FINAL").contains(m.state())) return m;
        if (!m.expiresAt().isAfter(Instant.now())) { event(p, messageId, "EXPIRED", null); return message(p, messageId, "en"); }
        String address = db.queryForObject("select address from nt_message where tenant_id=? and message_id=?", String.class, tenant, messageId);
        if (!consented(tenant, m.recipientRef(), m.channel())) throw gate.reject(p, "NOTIFICATION_DISPATCH", "nt_message", messageId.toString(), "communication", "CONSENT_WITHDRAWN");
        var transport = transports.stream().filter(t -> t.supports(address)).findFirst().orElseThrow(() -> gate.reject(p, "NOTIFICATION_DISPATCH", "nt_message", messageId.toString(), "communication", "UNKNOWN_ADDRESS"));
        int status = transport.send(m.channel(), address, m.body());
        db.update("insert into nt_attempt(tenant_id,attempt_id,message_id,http_status) values (?,?,?,?)", tenant, attemptId, messageId, status);
        if (status >= 200 && status < 300) event(p, messageId, "SENT", "accepted:" + status);
        else event(p, messageId, m.attempts().size() + 1 >= MAX_ATTEMPTS ? "FAILED_FINAL" : "FAILED", "status:" + status);
        audit.record(p, "NOTIFICATION_DISPATCH", "nt_message", messageId.toString(), "communication", "status=" + status);
        return message(p, messageId, "en");
    }

    /** A delivery receipt from the transport. It proves delivery to a device, not that a person read or acted. */
    @Transactional
    public MessageView recordReceipt(Principal p, UUID messageId, String deliveryRef) {
        gate.require(p, "NOTIFICATION_RECEIPT", OPERATE);
        Check.match(deliveryRef, Check.REF, "deliveryRef");
        MessageView m = message(p, messageId, "en");
        if (m.state().equals("DELIVERED")) return m;
        if (!m.state().equals("SENT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + m.state());
        event(p, messageId, "DELIVERED", deliveryRef);
        audit.record(p, "NOTIFICATION_RECEIPT", "nt_message", messageId.toString(), "communication", "DELIVERED");
        return message(p, messageId, "en");
    }

    @Transactional
    public MessageView acknowledge(Principal p, UUID messageId) {
        gate.require(p, "NOTIFICATION_ACK", ACK);
        MessageView m = message(p, messageId, "en");
        if (!m.recipientRef().equals(p.actor())) throw gate.reject(p, "NOTIFICATION_ACK", "nt_message", messageId.toString(), "communication", "NOT_RECIPIENT");
        if (m.state().equals("ACKNOWLEDGED")) return m;
        if (!Set.of("SENT", "DELIVERED", "ESCALATED").contains(m.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + m.state());
        event(p, messageId, "ACKNOWLEDGED", null);
        audit.record(p, "NOTIFICATION_ACK", "nt_message", messageId.toString(), "communication", "ACKNOWLEDGED");
        return message(p, messageId, "en");
    }

    @Transactional
    public MessageView escalate(Principal p, UUID messageId, String toRecipient) {
        gate.require(p, "NOTIFICATION_ESCALATE", OPERATE);
        Check.match(toRecipient, Check.OPAQUE, "toRecipient");
        MessageView m = message(p, messageId, "en");
        if (m.state().equals("ESCALATED") && ("to:" + toRecipient).equals(m.detail())) return m;
        boolean unanswered = Set.of("SENT", "DELIVERED", "FAILED_FINAL").contains(m.state());
        if (!unanswered || m.ackBy() == null || m.ackBy().isAfter(Instant.now())) throw gate.reject(p, "NOTIFICATION_ESCALATE", "nt_message", messageId.toString(), "communication", "NOT_OVERDUE");
        event(p, messageId, "ESCALATED", "to:" + toRecipient);
        audit.record(p, "NOTIFICATION_ESCALATE", "nt_message", messageId.toString(), "communication", "ESCALATED");
        return message(p, messageId, "en");
    }

    @Transactional(readOnly = true)
    public MessageView detail(Principal p, UUID id, String lang) { gate.require(p, "NOTIFICATION_READ", READ); return message(p, id, lang); }

    @Transactional(readOnly = true)
    public List<MessageView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    /** Keyset page of all messages, newest first. */
    @Transactional(readOnly = true)
    public Keyset.Page<MessageView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "NOTIFICATION_LIST", READ);
        return page(p, "", new Object[] { p.scope().tenantId() }, cursor, limit, "en");
    }

    /** Keyset page of the caller's own messages. */
    @Transactional(readOnly = true)
    public Keyset.Page<MessageView> inboxPage(Principal p, String lang, String cursor, Integer limit) {
        gate.require(p, "NOTIFICATION_INBOX", ACK);
        return page(p, " and recipient_ref=?", new Object[] { p.scope().tenantId(), p.actor() }, cursor, limit, lang);
    }

    private Keyset.Page<MessageView> page(Principal p, String extra, Object[] leading, String cursor, Integer limit, String lang) {
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var ids = db.query("select message_id, created_at from nt_message where tenant_id=?" + extra + " and " + Keyset.seek("created_at", "message_id") + Keyset.order("created_at", "message_id") + "limit ?",
            Keyset.keyed((rs, i) -> rs.getObject("message_id", UUID.class), "created_at", "message_id"), Keyset.binds(after, size, leading));
        var pg = Keyset.page(ids, size);
        return new Keyset.Page<>(pg.items().stream().map(i -> message(p, i, lang)).toList(), pg.nextCursor());
    }

    /** A recipient sees only their own messages. */
    @Transactional(readOnly = true)
    public List<MessageView> inbox(Principal p, String lang) { return Keyset.all((c, n) -> inboxPage(p, lang, c, n)); }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "NOTIFICATION_REPORT", READ);
        Map<String, Long> byState = new TreeMap<>(); long[] n = new long[4];
        UUID t = p.scope().tenantId();
        // Every message in one pass: its latest state, whether any attempt failed, and when it was last acknowledged.
        db.query("select coalesce(l.state,'QUEUED'),count(*),count(*) filter (where f.message_id is not null),count(*) filter (where l.state='ACKNOWLEDGED' and m.ack_by is not null and a.at<=m.ack_by),"
            + "count(*) filter (where l.state='ACKNOWLEDGED' and m.ack_by is not null and a.at>m.ack_by),count(*) filter (where coalesce(l.state,'QUEUED') not in ('QUEUED','EXPIRED','ACKNOWLEDGED') and m.ack_by<?) from nt_message m"
            + " left join (select distinct on (message_id) message_id,state from nt_event where tenant_id=? order by message_id,seq desc) l on l.message_id=m.message_id"
            + " left join (select message_id,max(occurred_at) as at from nt_event where tenant_id=? and state='ACKNOWLEDGED' group by message_id) a on a.message_id=m.message_id"
            + " left join (select distinct message_id from nt_attempt where tenant_id=? and http_status>=300) f on f.message_id=m.message_id where m.tenant_id=? group by 1",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> { byState.put(rs.getString(1), rs.getLong(2)); for (int k = 0; k < 4; k++) n[k] += rs.getLong(k + 3); }, Timestamp.from(Instant.now()), t, t, t, t);
        return new Report(byState, n[0], n[1], n[2], n[3]);
    }
}
