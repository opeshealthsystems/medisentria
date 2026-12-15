package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.exchange.ExchangeService;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.workflow.WorkflowService;
import com.opeshealth.medisentria.workflow.WorkflowService.StateDef;
import com.opeshealth.medisentria.workflow.WorkflowService.TransitionDef;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Report totals must not depend on the list page size: 250 rows (more than one page of 200) are all counted. Synthetic data only. */
class KeysetReportCompletenessIntegrationTest extends FoundationTestBase {
    @Autowired ExchangeService exchange;
    @Autowired OutbreakService outbreak;
    @Autowired WorkflowService workflow;
    @Autowired com.opeshealth.medisentria.documents.DocumentService documents;

    @Test void exchangeReportCountsEveryPendingMessage() {
        UUID t = UUID.randomUUID(); String admin = subject("ex");
        grant(t, admin, "integration_admin", "data_exchange");
        adminSql("insert into ix_outbox(tenant_id,event_id,destination,purpose,contract_version,payload,payload_hash,created_by,created_at)"
            + " select ?, gen_random_uuid(), 'mock:ok', 'page_report', 'v1', '{}', repeat('0',64), 'fixture', now() - (n || ' minutes')::interval from generate_series(1,250) n", t);
        var r = exchange.report(principal(t, admin));
        assertEquals(250, r.outboxPending());
        assertTrue(r.oldestPendingSeconds() >= 249 * 60, "the oldest message is on the last page");
    }

    @Test void outbreakReportCountsEveryEvaluation() {
        UUID t = UUID.randomUUID(); String epi = subject("epi");
        grant(t, epi, "epidemiologist", "outbreak_detection");
        UUID th = UUID.randomUUID();
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'B50',7,1,50,'v1','fixture')", t, th);
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by)"
            + " select ?, gen_random_uuid(), ?, current_date - n, current_date - n - 7, 3, 90, 'THRESHOLD_EXCEEDED', 'fixture' from generate_series(1,250) n", t, th);
        var r = outbreak.report(principal(t, epi));
        assertEquals(250, r.evaluations());
        assertEquals(250, r.signals());
    }

    @Test void workflowReportCountsEveryInstance() {
        UUID t = UUID.randomUUID(); String admin = subject("adm"), reviewer = subject("rev");
        grant(t, admin, "workflow_admin", "workflow_operations"); grant(t, reviewer, "government_reviewer", "workflow_operations");
        UUID def = UUID.randomUUID();
        workflow.propose(principal(t, admin), def, "PAGE_FLOW", 1, List.of(new StateDef("DRAFT", "INITIAL", null), new StateDef("DONE", "TERMINAL", null)), List.of(new TransitionDef("DRAFT", "DONE", "workflow_admin")));
        workflow.decide(principal(t, reviewer), def, "APPROVE", "approval:wf");
        for (int i = 0; i < 250; i++) {
            UUID id = UUID.randomUUID();
            adminSql("insert into wf_instance(tenant_id,instance_id,def_id,subject_ref,started_by) values (?,?,?,?,'fixture')", t, id, def, "case:bulk-" + i);
            adminSql("insert into wf_instance_event(tenant_id,instance_id,from_state,to_state,actor) values (?,?,null,'DRAFT','fixture')", t, id);
        }
        var r = workflow.report(principal(t, reviewer));
        assertEquals(250, r.running());
        assertEquals(250L, r.byDefinition().get("PAGE_FLOW v1"));
    }

    @Test void documentReportCountsEveryDocumentAndRetentionException() {
        UUID t = UUID.randomUUID(); String officer = subject("doc");
        grant(t, officer, "document_officer", "document_management");
        adminSql("insert into doc_document(tenant_id,doc_id,owner_ref,subject_ref,classification,content_type,retention_until,created_by,created_at)"
            + " select ?, gen_random_uuid(), 'owner:syn', 'subject:syn-' || n, 'INTERNAL', 'text/plain', current_date - 1, 'fixture', now() - (n || ' minutes')::interval from generate_series(1,250) n", t);
        var r = documents.report(principal(t, officer));
        assertEquals(250L, r.byState().values().stream().mapToLong(Long::longValue).sum(), "every document is counted, not one page");
        assertEquals(250, r.retentionExpiredNotDisposed(), "the oldest documents are on the last page");
    }
}
