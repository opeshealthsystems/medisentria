package com.opeshealth.medisentria.forms;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.forms.FormRules.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-11 forms engine. Invariants: bilingual typed fields only; branching is "show when an earlier field equals a value" (no expressions); an identifier
 * field must be declared and justified so unnecessary identifiers are not collected; a form is published by someone other than its author; a response
 * records the exact form version, is checked against that version, and a retired version accepts no new responses while old responses keep theirs.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class FormService {
    static final Set<String> PURPOSE = Set.of("form_collection");
    public static final Gate.Requirement DESIGN = Gate.Requirement.of(Set.of("form_admin"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("clinical_reviewer"), PURPOSE, true);
    public static final Gate.Requirement SUBMIT = Gate.Requirement.of(Set.of("data_collector"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("form_admin", "clinical_reviewer", "data_collector"), PURPOSE, false);

    public record FieldDef(String id, String type, boolean required, String labelEn, String labelFr, List<String> choices, BigDecimal min, BigDecimal max, String showIfField, String showIfValue, String justificationRef) {}
    public record FormView(UUID formId, String formKey, int version, String state, String proposedBy, List<FieldDef> fields, long responses) {}
    public record ResponseView(UUID responseId, UUID formId, String formKey, int version, String submittedBy, Map<String, String> answers, Instant createdAt) {}
    public record Report(Map<String, Long> formsByState, Map<String, Long> responsesByVersion, List<String> proposedNotPublished) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public FormService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static final String STATE = "coalesce((select e.state from fm_form_event e where e.tenant_id=f.tenant_id and e.form_id=f.form_id order by e.seq desc limit 1),'PROPOSED')";
    private static Field rule(FieldDef d) { return new Field(d.id(), d.type(), d.required(), d.labelEn(), d.labelFr(), d.choices(), d.min(), d.max(), d.showIfField(), d.showIfValue(), d.justificationRef()); }

    private List<FieldDef> fields(UUID tenant, UUID id) {
        return db.query("select field_id,field_type,required,label_en,label_fr,choices,min_value,max_value,show_if_field,show_if_value,justification_ref from fm_field where tenant_id=? and form_id=? order by ordinal",
            (rs, i) -> new FieldDef(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getString(5), rs.getString(6) == null ? null : Arrays.asList(rs.getString(6).split(",")), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9), rs.getString(10), rs.getString(11)), tenant, id);
    }
    private FormView form(Principal p, UUID id) {
        var h = db.query("select f.form_key,f.version,f.proposed_by," + STATE + " as st,(select count(*) from fm_response r where r.tenant_id=f.tenant_id and r.form_id=f.form_id) as n from fm_form f where f.tenant_id=? and f.form_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString("st"), rs.getLong("n") }, p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = h.getFirst();
        return new FormView(id, (String) r[0], (Integer) r[1], (String) r[3], (String) r[2], fields(p.scope().tenantId(), id), (Long) r[4]);
    }

    @Transactional
    public FormView propose(Principal p, UUID id, String key, int version, List<FieldDef> fields) {
        gate.require(p, "FORM_PROPOSE", DESIGN);
        Check.required(id, "formId"); Check.match(key, Check.CODE, "formKey");
        if (version < 1 || version > 1000 || fields == null || fields.size() > 100) throw new IllegalArgumentException("Invalid form");
        for (FieldDef f : fields) { Check.text(f.labelEn() == null ? "" : f.labelEn(), 200, "labelEn"); Check.text(f.labelFr() == null ? "" : f.labelFr(), 200, "labelFr"); if (f.choices() != null) for (String c : f.choices()) Check.match(c, Check.CODE, "choice"); if (f.justificationRef() != null) Check.match(f.justificationRef(), Check.REF, "justificationRef"); }
        var prior = db.query("select form_key,version from fm_form where tenant_id=? and form_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2) }, p.scope().tenantId(), id);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(key) && prior.getFirst()[1].equals(version) && fields(p.scope().tenantId(), id).equals(fields)) return form(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String problem = FormRules.validate(fields.stream().map(FormService::rule).toList());
        if (problem != null) throw gate.reject(p, "FORM_PROPOSE", "fm_form", id.toString(), "form_collection", problem);
        if (!db.queryForList("select 1 from fm_form where tenant_id=? and form_key=? and version=?", Integer.class, p.scope().tenantId(), key, version).isEmpty()) throw new FoundationExceptions.Conflict("FORM_VERSION_EXISTS");
        db.update("insert into fm_form(tenant_id,form_id,form_key,version,proposed_by) values (?,?,?,?,?)", p.scope().tenantId(), id, key, version, p.actor());
        int n = 0;
        for (FieldDef f : fields) db.update("insert into fm_field(tenant_id,form_id,field_id,ordinal,field_type,required,label_en,label_fr,choices,min_value,max_value,show_if_field,show_if_value,justification_ref) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, f.id(), ++n, f.type(), f.required(), f.labelEn(), f.labelFr(), f.choices() == null ? null : String.join(",", f.choices()), f.min(), f.max(), f.showIfField(), f.showIfValue(), f.justificationRef());
        audit.record(p, "FORM_PROPOSE", "fm_form", id.toString(), "form_collection", "PROPOSED");
        return form(p, id);
    }

    /** APPROVE publishes, REJECT declines, RETIRE stops new responses. Publishing and retiring need a person other than the author and recent multi-factor sign-in. */
    @Transactional
    public FormView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "FORM_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT", "RETIRE"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        FormView f = form(p, id);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "RETIRED"; };
        if (f.state().equals(target)) return f;
        boolean ok = target.equals("RETIRED") ? f.state().equals("APPROVED") : f.state().equals("PROPOSED");
        if (!ok) throw new FoundationExceptions.Conflict("INVALID_STATE_" + f.state());
        if (p.actor().equals(f.proposedBy())) throw gate.reject(p, "FORM_DECIDE", "fm_form", id.toString(), "form_collection", "SELF_REVIEW_FORM");
        db.update("insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "FORM_DECIDE", "fm_form", id.toString(), "form_collection", target);
        return form(p, id);
    }

    @Transactional
    public ResponseView submit(Principal p, UUID responseId, UUID formId, Map<String, String> answers) {
        gate.require(p, "FORM_SUBMIT", SUBMIT);
        Check.required(responseId, "responseId"); Check.required(formId, "formId");
        if (answers == null || answers.size() > 100) throw new IllegalArgumentException("Invalid answers");
        Map<String, String> clean = new TreeMap<>();
        answers.forEach((k, v) -> { if (v != null && !v.isBlank()) clean.put(k, v); });
        answers = clean;
        var prior = db.query("select form_id from fm_response where tenant_id=? and response_id=?", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), responseId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(formId) && answersOf(p, responseId).equals(clean)) return response(p, responseId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        FormView f = form(p, formId);
        if (f.state().equals("RETIRED")) throw gate.reject(p, "FORM_SUBMIT", "fm_form", formId.toString(), "form_collection", "FORM_RETIRED");
        if (!f.state().equals("APPROVED")) throw gate.reject(p, "FORM_SUBMIT", "fm_form", formId.toString(), "form_collection", "FORM_NOT_PUBLISHED");
        String problem = FormRules.check(f.fields().stream().map(FormService::rule).toList(), answers);
        if (problem != null) throw gate.reject(p, "FORM_SUBMIT", "fm_form", formId.toString(), "form_collection", problem);
        db.update("insert into fm_response(tenant_id,response_id,form_id,submitted_by) values (?,?,?,?)", p.scope().tenantId(), responseId, formId, p.actor());
        for (var e : answers.entrySet()) if (e.getValue() != null && !e.getValue().isBlank()) db.update("insert into fm_answer(tenant_id,response_id,field_id,answer_value) values (?,?,?,?)", p.scope().tenantId(), responseId, e.getKey(), e.getValue());
        audit.record(p, "FORM_SUBMIT", "fm_response", responseId.toString(), "form_collection", "SUBMITTED");
        return response(p, responseId);
    }
    private Map<String, String> answersOf(Principal p, UUID id) {
        Map<String, String> m = new TreeMap<>();
        db.query("select field_id,answer_value from fm_answer where tenant_id=? and response_id=?", (rs, i) -> { m.put(rs.getString(1), rs.getString(2)); return null; }, p.scope().tenantId(), id);
        return m;
    }
    private ResponseView response(Principal p, UUID id) {
        var h = db.query("select r.form_id,f.form_key,f.version,r.submitted_by,r.created_at from fm_response r join fm_form f on f.tenant_id=r.tenant_id and f.form_id=r.form_id where r.tenant_id=? and r.response_id=?",
            (rs, i) -> new ResponseView(id, rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), null, rs.getTimestamp(5).toInstant()), p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        var r = h.getFirst();
        return new ResponseView(id, r.formId(), r.formKey(), r.version(), r.submittedBy(), answersOf(p, id), r.createdAt());
    }

    @Transactional(readOnly = true)
    public ResponseView responseDetail(Principal p, UUID id) { gate.require(p, "FORM_RESPONSE_READ", READ); return response(p, id); }

    @Transactional(readOnly = true)
    public List<ResponseView> responses(Principal p, UUID formId) { return responsesPage(p, formId, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ResponseView> responsesPage(Principal p, UUID formId, String cursor, Integer limit) {
        gate.require(p, "FORM_RESPONSE_LIST", READ);
        form(p, formId);
        return Keyset.ofIds(db, "fm_response", "response_id", " and form_id=?", p.scope().tenantId(), new Object[] { formId }, cursor, limit, i -> response(p, i));
    }

    @Transactional(readOnly = true)
    public FormView detail(Principal p, UUID id) { gate.require(p, "FORM_READ", READ); return form(p, id); }

    @Transactional(readOnly = true)
    public List<FormView> forms(Principal p) { return formsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<FormView> formsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "FORM_LIST", READ);
        return Keyset.ofIds(db, "fm_form", "form_id", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> form(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "FORM_REPORT", READ);
        Map<String, Long> states = new TreeMap<>(), use = new TreeMap<>(); List<String> pending = new ArrayList<>();
        UUID t = p.scope().tenantId();
        db.query("select f.form_key,f.version," + STATE + ",coalesce(r.n,0) from fm_form f left join (select form_id,count(*) as n from fm_response where tenant_id=? group by form_id) r on r.form_id=f.form_id where f.tenant_id=?", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            String name = rs.getString(1) + " v" + rs.getInt(2);
            states.merge(rs.getString(3), 1L, Long::sum); use.put(name, rs.getLong(4));
            if (rs.getString(3).equals("PROPOSED")) pending.add(name);
        }, t, t);
        return new Report(states, use, pending);
    }
}
