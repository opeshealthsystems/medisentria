package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Health advice, and the names of diseases and vaccines, as citizens read them. One person proposes a version, another approves it with a fresh two-step sign-in. Only an approved version is ever shown. */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class HealthTextService {
    private static final String PURPOSE = "immunisation_programme";
    public record Command(UUID textId, String kind, String code, String nameEn, String nameFr, List<String> tipsEn, List<String> tipsFr) {}
    /** version counts the versions of one code. state: PROPOSED, IN_FORCE, REPLACED, REJECTED or WITHDRAWN. */
    public record Version(UUID textId, String kind, String code, int version, String nameEn, String nameFr, List<String> tipsEn, List<String> tipsFr, boolean specimen, String proposedBy, Instant proposedAt, String state) {}
    public record Name(String code, String en, String fr) {}
    public record Advice(String code, String nameEn, String nameFr, List<String> tipsEn, List<String> tipsFr, LocalDate approvedOn, boolean specimen) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    HealthTextService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    /** The newest approval or withdrawal of a code decides: after a withdrawal nothing is shown, not the version before. */
    private static final String IN_FORCE = "select * from (select distinct on (h.kind,h.code) h.*,e.state,e.occurred_at from mh_health_text h join mh_health_text_event e on e.tenant_id=h.tenant_id and e.text_id=h.text_id and e.state in ('APPROVED','WITHDRAWN') where h.tenant_id=? order by h.kind,h.code,e.seq desc) x where x.state='APPROVED' and x.kind=? order by x.code";
    static List<Name> vaccines(JdbcTemplate db, UUID t) { return db.query(IN_FORCE, (rs, i) -> new Name(rs.getString("code"), rs.getString("name_en"), rs.getString("name_fr")), t, "VACCINE"); }
    static List<Advice> advice(JdbcTemplate db, UUID t) {
        return db.query(IN_FORCE, (rs, i) -> new Advice(rs.getString("code"), rs.getString("name_en"), rs.getString("name_fr"), lines(rs.getString("tips_en")), lines(rs.getString("tips_fr")), rs.getTimestamp("occurred_at").toInstant().atZone(TextMessageService.zone()).toLocalDate(), rs.getBoolean("specimen")), t, "DISEASE");
    }
    private static List<String> lines(String s) { return s.isEmpty() ? List.of() : List.of(s.split("\n")); }

    private List<Version> versions(UUID t) {
        return db.query("select h.*,row_number() over (partition by h.kind,h.code order by h.seq)::int as version,l.state as last,coalesce(h.text_id=(select e.text_id from mh_health_text_event e join mh_health_text g on g.tenant_id=e.tenant_id and g.text_id=e.text_id where e.tenant_id=h.tenant_id and g.kind=h.kind and g.code=h.code and e.state in ('APPROVED','WITHDRAWN') order by e.seq desc limit 1),false) as newest"
                + " from mh_health_text h left join lateral (select e.state from mh_health_text_event e where e.tenant_id=h.tenant_id and e.text_id=h.text_id order by e.seq desc limit 1) l on true where h.tenant_id=? order by h.seq desc limit 500",
            (rs, i) -> { String last = rs.getString("last"); return new Version(rs.getObject("text_id", UUID.class), rs.getString("kind"), rs.getString("code"), rs.getInt("version"), rs.getString("name_en"), rs.getString("name_fr"), lines(rs.getString("tips_en")), lines(rs.getString("tips_fr")), rs.getBoolean("specimen"), rs.getString("proposed_by"), rs.getTimestamp("created_at").toInstant(),
                last == null ? "PROPOSED" : last.equals("APPROVED") ? rs.getBoolean("newest") ? "IN_FORCE" : "REPLACED" : last); }, t);
    }
    @Transactional(readOnly = true)
    public List<Version> list(Principal p) { gate.require(p, "CITIZEN_ADVICE_LIST", CitizenOfficeService.NOTICE_PROPOSE); return versions(p.scope().tenantId()); }

    private static String tips(List<String> all, String field) {
        if (all == null) return "";
        if (all.size() > 6) throw new IllegalArgumentException("Invalid " + field);
        return String.join("\n", all.stream().map(x -> Check.text(x, 160, field)).peek(x -> { if (x.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Invalid " + field); }).toList());
    }
    @Transactional
    public List<Version> propose(Principal p, Command c) {
        gate.require(p, "CITIZEN_ADVICE_PROPOSE", CitizenOfficeService.NOTICE_PROPOSE); UUID t = p.scope().tenantId(); Check.required(c, "command"); Check.required(c.textId(), "textId");
        Check.in(c.kind(), Set.of("DISEASE", "VACCINE"), "kind"); Check.match(c.code(), Check.CODE, "code"); String en = Check.text(c.nameEn(), 80, "nameEn"), fr = Check.text(c.nameFr(), 80, "nameFr"), tipsEn = tips(c.tipsEn(), "tipsEn"), tipsFr = tips(c.tipsFr(), "tipsFr");
        // Both languages say the same things: a line missing in one would reach only half of the readers.
        if (lines(tipsEn).size() != lines(tipsFr).size() || c.kind().equals("VACCINE") && !tipsEn.isEmpty()) throw new IllegalArgumentException("Invalid tipsFr");
        if (db.update("insert into mh_health_text(tenant_id,text_id,kind,code,name_en,name_fr,tips_en,tips_fr,proposed_by) values (?,?,?,?,?,?,?,?,?) on conflict do nothing", t, c.textId(), c.kind(), c.code(), en, fr, tipsEn, tipsFr, p.actor()) == 1)
            audit.record(p, "CITIZEN_ADVICE_PROPOSE", "mh_health_text", c.textId().toString(), PURPOSE, "PROPOSED");
        else if (db.queryForList("select 1 from mh_health_text where tenant_id=? and text_id=? and kind=? and code=? and name_en=? and name_fr=? and tips_en=? and tips_fr=? and proposed_by=?", Integer.class, t, c.textId(), c.kind(), c.code(), en, fr, tipsEn, tipsFr, p.actor()).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        return versions(t);
    }
    @Transactional
    public List<Version> decide(Principal p, UUID id, String state, String approvalRef) {
        gate.require(p, "CITIZEN_ADVICE_DECIDE", CitizenOfficeService.NOTICE_DECIDE); UUID t = p.scope().tenantId(); Check.in(state, Set.of("APPROVED", "REJECTED", "WITHDRAWN"), "state"); Check.match(approvalRef, Check.REF, "approvalRef");
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, t + "mh_health_text");
        Version v = versions(t).stream().filter(x -> x.textId().equals(id)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (!v.state().equals(state.equals("WITHDRAWN") ? "IN_FORCE" : "PROPOSED")) throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
        if (!state.equals("WITHDRAWN") && v.proposedBy().equals(p.actor())) throw gate.reject(p, "CITIZEN_ADVICE_DECIDE", "mh_health_text", id.toString(), PURPOSE, "SELF_APPROVAL");
        db.update("insert into mh_health_text_event(tenant_id,text_id,state,actor,approval_ref) values (?,?,?,?,?)", t, id, state, p.actor(), approvalRef);
        audit.record(p, "CITIZEN_ADVICE_DECIDE", "mh_health_text", id.toString(), PURPOSE, state);
        return versions(t);
    }
}
