package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The programme reports read whole registers in one statement. Each test fills an invented register with every combination of states and compares every published figure, for the whole organisation and for one
 * facility, with the same figure counted here record by record from the views a person opens. Invented data only.
 */
class ProgrammeReportFiguresIntegrationTest extends FoundationTestBase {
    @Autowired HivService hiv;
    @Autowired TuberculosisService tb;
    @Autowired NcdService ncd;
    @Autowired MaternalService maternal;
    @Autowired ChildHealthService children;
    @Autowired NtdService ntd;
    private static final int N = 240;
    private static final LocalDate TODAY = LocalDate.now();
    private final UUID t = UUID.randomUUID();
    private final String a = "facility:" + UUID.randomUUID(), b = "facility:" + UUID.randomUUID();

    /** Runs a block over i = 1..N with t (tenant), a and b (two facilities), pk (a programme pack) and e, r, m, at declared. */
    private void fill(String body) {
        adminSql("do $$ declare t uuid := '" + t + "'; a text := '" + a + "'; b text := '" + b + "'; pk uuid := gen_random_uuid(); pol uuid := gen_random_uuid(); wf uuid := gen_random_uuid(); e uuid; r uuid; m uuid; k int; at timestamptz; f text; begin"
            + " insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (t,pol,'ICD-10-WHO','2019','X1',24,'basis','fixture');"
            + " insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (t,wf,'wf',1,'fixture');"
            + " insert into pk_pack(tenant_id,pack_id,programme_ref,version_label,environment,case_policy_id,workflow_def_id,report_policy_ref,authored_by) values (t,pk,'fixture','v1','SYNTHETIC',pol,wf,'report:x','fixture');"
            + " perform setseed(0.42); for i in 1.." + N + " loop e := gen_random_uuid(); r := gen_random_uuid(); at := now() - make_interval(days => 20 + i % 60, mins => i); f := case i % 3 when 0 then a when 1 then b end; " + body + " end loop; end $$");
    }
    private static String episode(String condition) {
        return "insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (t,e,'link:'||i,'ICD-10-WHO','2019'," + condition + ",'fixture',at);"
            + " if i % 11 <> 0 then insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (t,e,case when i % 7 = 0 then 'PROBABLE' else 'CONFIRMED' end,'FIXTURE','fixture'); end if;";
    }
    private Principal person(String role, String purpose, String scope) { String s = subject("who"); grant(t, s, role, purpose, scope); return principal(t, s); }
    private static <T> List<T> all(IntFunction<List<T>> page) {
        List<T> out = new ArrayList<>();
        for (int i = 0; ; i++) { List<T> x = page.apply(i); out.addAll(x); if (x.size() < ProgrammePaging.PAGE) return out; }
    }
    private static <T> long count(List<T> rows, Predicate<T> p) { return rows.stream().filter(p).count(); }

    @Test
    void hiv_figures_and_working_lists_equal_the_records_one_by_one() {
        fill(episode("'B20'") + " insert into hiv_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,created_by,created_at) values (t,r,e,pk,'HIV-'||i,'fixture',at);"
            + " if f is not null then insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (t,'hiv',r,b,'fixture'),(t,'hiv',r,f,'fixture'); end if;"
            + " for k in 1..((i / 3) % 6) loop m := gen_random_uuid(); insert into hiv_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) select t,m,r,x[1],'evidence:x',x[2],at + make_interval(days => k),'fixture',at + make_interval(days => (random()*15)::int)"
            + " from (select (array[array['TREATMENT_START','STARTED'],array['VIRAL_LOAD','SUPPRESSED'],array['VIRAL_LOAD','NOT_SUPPRESSED'],array['VIRAL_LOAD','INVALID_SAMPLE'],array['FOLLOW_UP_VISIT','ATTENDED'],array['OUTCOME','DIED']])[g:g] as y from (select 1 + ((i + k * k) % 6) as g) q) z, lateral (select array[y[1][1],y[1][2]] as x) w;"
            + " if random() < 0.8 then insert into hiv_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (t,m,case when random() < 0.85 then 'VERIFIED' else 'REJECTED' end,'OK','fixture'); end if; end loop;"
            + " for k in 1..((i / 3) % 3) loop insert into hiv_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor,occurred_at) values (t,gen_random_uuid(),r,'fixture',current_date + (i % 9) - 4,'DUE','fixture',at + make_interval(days => k * 4)); end loop;");
        for (String scope : List.of("tenant", a)) {
            Principal p = person("hiv_programme_officer", "hiv_programme", scope);
            var rows = all(i -> hiv.list(p, i));
            assertTrue(rows.size() > 50);
            var in = rows.stream().filter(HivService.RecordView::stillConfirmed).toList();
            Predicate<HivService.MilestoneView> ok = m -> "VERIFIED".equals(m.verification());
            Predicate<HivService.RecordView> treated = r -> r.milestones().stream().anyMatch(m -> ok.test(m) && m.kind().equals("TREATMENT_START"));
            java.util.function.Function<HivService.RecordView, String> load = r -> r.milestones().stream().filter(m -> ok.test(m) && m.kind().equals("VIRAL_LOAD") && !m.resultCode().equals("INVALID_SAMPLE")).map(HivService.MilestoneView::resultCode).reduce((x, y) -> y).orElse(null);
            long tested = count(in, r -> treated.test(r) && load.apply(r) != null), low = count(in, r -> treated.test(r) && "SUPPRESSED".equals(load.apply(r)));
            var report = hiv.report(p);
            assertEquals(List.of(HivService.cell("ENROLLED_CONFIRMED", in.size()), HivService.cell("ON_TREATMENT", count(in, treated)), HivService.cell("VIRAL_LOAD_TESTED", tested), HivService.cell("VIRAL_LOAD_SUPPRESSED", low)), report.cascade());
            assertEquals(in.stream().mapToLong(r -> count(r.milestones(), m -> m.verification() == null)).sum(), report.unverifiedMilestones());
            assertEquals(count(in, r -> r.followUp() != null && r.followUp().overdue()), report.followUpOverdue());
            assertTrue(tested > 0 && report.followUpOverdue() > 0 && report.unverifiedMilestones() > 0, "the invented register reaches every figure");
            lists(rows, HivService.RecordView::recordId, (show, search) -> all(i -> hiv.list(p, i, show, search, null)), r -> r.milestones().stream().anyMatch(m -> m.verification() == null), r -> r.followUp() != null && r.followUp().overdue(), r -> r.latestOutcome() != null, HivService.RecordView::enrolmentRef);
        }
    }

    private interface Narrow<R> { List<R> read(String show, String search); }
    /** Each choice of the working list gives exactly the records whose own view says so, in the same order; a percent sign in the search is a plain character. */
    private static <R> void lists(List<R> rows, java.util.function.Function<R, UUID> id, Narrow<R> read, Predicate<R> check, Predicate<R> late, Predicate<R> ended, java.util.function.Function<R, String> ref) {
        Map<String, Predicate<R>> want = Map.of("CHECK", check, "LATE", late, "IN", ended.negate(), "END", ended);
        want.forEach((show, p) -> assertEquals(rows.stream().filter(p).map(id).toList(), read.read(show, null).stream().map(id).toList(), show));
        String part = ref.apply(rows.getFirst()).toLowerCase(Locale.ROOT);
        assertEquals(rows.stream().filter(r -> ref.apply(r).toLowerCase(Locale.ROOT).contains(part)).map(id).toList(), read.read(null, part).stream().map(id).toList());
        assertTrue(read.read(null, "%").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> read.read("ANYTHING", null));
    }

    @Test
    void tuberculosis_figures_and_working_lists_equal_the_records_one_by_one() {
        fill(episode("'A15'") + " insert into tb_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,facility_ref,created_by,created_at) values (t,r,e,pk,'TB-'||i,coalesce(f,'facility:elsewhere'),'fixture',at);"
            + " for k in 1..(i % 5) loop m := gen_random_uuid(); insert into tb_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) values (t,m,r,(array['DIAGNOSTIC_TEST','TREATMENT_START','FOLLOW_UP_VISIT','OUTCOME'])[1 + (i + k) % 4],'evidence:x',"
            + " case (i + k) % 4 when 0 then (array['POSITIVE','NEGATIVE'])[1 + i % 2] when 1 then 'STARTED' when 2 then 'ATTENDED' else (array['CURED','TREATMENT_COMPLETED','TREATMENT_FAILED','DIED','LOST_TO_FOLLOW_UP','NOT_EVALUATED'])[1 + (i / 4) % 6] end,at + make_interval(days => k),'fixture',at + make_interval(days => (random()*15)::int));"
            + " if random() < 0.8 then insert into tb_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (t,m,case when random() < 0.85 then 'VERIFIED' else 'REJECTED' end,'OK','fixture'); end if; end loop;"
            + " for k in 1..(i % 4) loop m := gen_random_uuid(); insert into tb_transfer(tenant_id,transfer_id,record_id,transfer_ref,from_facility,to_facility,actor) values (t,m,r,'T-'||i||'-'||k,'facility:origin',case when (i + k) % 2 = 0 then a else b end,'fixture');"
            + " if k < 3 or i % 8 = 3 then insert into tb_transfer_acknowledgement(tenant_id,transfer_id,decision,reason_code,actor) values (t,m,case when (i + k) % 5 = 0 then 'DECLINED' else 'ACCEPTED' end,'OK','fixture'); end if; end loop;"
            + " for k in 1..((i / 3) % 3) loop insert into tb_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor,occurred_at) values (t,gen_random_uuid(),r,'fixture',current_date + (i % 9) - 4,'DUE','fixture',at + make_interval(days => k * 4)); end loop;");
        for (String scope : List.of("tenant", a)) {
            Principal p = person("tb_programme_officer", "tb_programme", scope);
            var rows = all(i -> tb.list(p, i));
            var in = rows.stream().filter(r -> r.stillConfirmed() && (scope.equals("tenant") || r.holdingFacility().equals(a))).toList();
            Predicate<TuberculosisService.MilestoneView> ok = m -> "VERIFIED".equals(m.verification());
            var report = tb.report(p);
            List<TuberculosisService.Cell> want = new ArrayList<>(List.of(TuberculosisService.cell("ENROLLED_CONFIRMED", in.size()),
                TuberculosisService.cell("BACTERIOLOGICALLY_CONFIRMED", count(in, r -> r.milestones().stream().anyMatch(m -> ok.test(m) && m.kind().equals("DIAGNOSTIC_TEST") && m.resultCode().equals("POSITIVE")))),
                TuberculosisService.cell("TREATMENT_STARTED", count(in, r -> r.milestones().stream().anyMatch(m -> ok.test(m) && m.kind().equals("TREATMENT_START"))))));
            for (String o : List.of("CURED", "TREATMENT_COMPLETED", "TREATMENT_FAILED", "DIED", "LOST_TO_FOLLOW_UP", "NOT_EVALUATED")) want.add(TuberculosisService.cell("OUTCOME_" + o, count(in, r -> o.equals(r.outcome()))));
            assertEquals(want, report.indicators());
            Map<String, Long> held = new TreeMap<>(); in.forEach(r -> held.merge(r.holdingFacility(), 1L, Long::sum));
            assertEquals(held.entrySet().stream().map(e -> { var c = TuberculosisService.cell(e.getKey(), e.getValue()); return new TuberculosisService.FacilityCell(e.getKey(), c.value(), c.suppressed()); }).toList(), report.byFacility());
            assertEquals(count(in, r -> r.pendingTransfer() != null), report.pendingTransfers());
            assertEquals(in.stream().mapToLong(r -> count(r.milestones(), m -> m.verification() == null)).sum(), report.unverifiedMilestones());
            assertEquals(count(in, r -> r.followUp() != null && r.followUp().overdue()), report.followUpOverdue());
            assertTrue(report.pendingTransfers() > 0 && report.followUpOverdue() > 0);
            lists(rows, TuberculosisService.RecordView::recordId, (show, search) -> all(i -> tb.list(p, i, show, search, null)), r -> r.milestones().stream().anyMatch(m -> m.verification() == null), r -> r.followUp() != null && r.followUp().overdue(), r -> r.outcome() != null, TuberculosisService.RecordView::enrolmentRef);
        }
    }

    @Test
    void noncommunicable_disease_figures_and_working_lists_equal_the_records_one_by_one() {
        fill(episode("(array['I10','E11','J45'])[1 + i % 3]") + " insert into ncd_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,care_plan_ref,created_by,created_at) values (t,r,e,pk,'NCD-'||i,'plan:x','fixture',at);"
            + " if f is not null then insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (t,'ncd',r,case when i % 6 = 0 then b else f end,'fixture'); end if;"
            // Two checks at the same moment: the tie is broken by the identifier, as in the record view.
            + " for k in 1..(i % 6) loop m := gen_random_uuid(); insert into ncd_monitoring(tenant_id,monitoring_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) values (t,m,r,(array['MONITORING_VISIT','BLOOD_PRESSURE_CONTROL','GLYCAEMIC_CONTROL','BLOOD_PRESSURE_CONTROL','OUTCOME'])[1 + (i + k) % 5],'evidence:x',"
            + " case (i + k) % 5 when 0 then (array['ATTENDED','MISSED'])[1 + i % 2] when 4 then 'DISCHARGED' else (array['CONTROLLED','NOT_CONTROLLED'])[1 + (random() < 0.5)::int] end,at + make_interval(days => 3 * (k / 2)),'fixture',at);"
            + " if random() < 0.8 then insert into ncd_monitoring_review(tenant_id,monitoring_id,decision,reason_code,actor) values (t,m,case when random() < 0.85 then 'VERIFIED' else 'REJECTED' end,'OK','fixture'); end if; end loop;"
            + " if i % 4 <> 0 then insert into ncd_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor,occurred_at) values (t,gen_random_uuid(),r,'fixture',current_date + (i % 9) - 4,'DUE','fixture',at + make_interval(days => i % 5)); end if;");
        for (String scope : List.of("tenant", b)) {
            Principal p = person("ncd_officer", "ncd_programme", scope);
            var rows = all(i -> ncd.list(p, i));
            var active = rows.stream().filter(NcdService.RecordView::active).toList();
            var report = ncd.report(p);
            Map<String, Long> by = new TreeMap<>();
            for (var r : active) by.merge(adminText("select condition_code from disease_episode where tenant_id=? and episode_id=?", t, r.episodeId()), 1L, Long::sum);
            assertEquals(NcdService.conditionCells(by), report.activeByCondition());
            assertEquals(NcdService.cell("ACTIVE_COHORT", active.size()), report.cells().get(0));
            assertEquals(NcdService.cell("LATEST_CONTROL_VERIFIED_CONTROLLED", count(active, r -> { var m = NcdService.latestVerifiedControl(r.monitoring()); return m != null && m.resultCode().equals("CONTROLLED"); })), report.cells().get(1));
            long done = count(active, r -> r.followUp() != null && r.followUp().done()), late = count(active, r -> r.followUp() != null && r.followUp().overdue());
            assertEquals(NcdService.followUpCells(done + late, done, late), report.cells().subList(2, 5));
            assertEquals(rows.stream().mapToLong(r -> count(r.monitoring(), m -> m.verification() == null)).sum(), report.unverifiedMonitoring());
            assertTrue(done > 0 && late > 0);
            lists(rows, NcdService.RecordView::recordId, (show, search) -> all(i -> ncd.list(p, i, show, search, null)), r -> r.monitoring().stream().anyMatch(m -> m.verification() == null), r -> r.followUp() != null && r.followUp().overdue(), r -> r.latestOutcome() != null, NcdService.RecordView::enrolmentRef);
        }
    }

    @Test
    void maternal_figures_equal_the_episodes_one_by_one() {
        fill(" insert into mn_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) select t,q,'Invented','Person',current_date - 9000,'female','X','fixture' from unnest(array[r,md5('mother'||(i % 90)||t)::uuid,md5('child'||(i % 70)||t)::uuid]) q on conflict do nothing;"
            + " insert into mn_episode(tenant_id,episode_id,mother_id,pack_id,episode_ref,expected_delivery,expected_delivery_basis,proposed_by,created_at,facility_ref) values (t,e,md5('mother'||(i % 90)||t)::uuid,pk,'MN-'||i,case when i % 4 <> 0 then current_date end,case when i % 4 <> 0 then 'ULTRASOUND' end,'fixture',at,substr(f,10)::uuid);"
            + " if i % 6 <> 0 then insert into mn_episode_event(tenant_id,episode_id,state,reason_code,actor) values (t,e,case when i % 10 = 0 then 'REJECTED' else 'APPROVED' end,'OK','fixture'); end if;"
            + " if i % 15 = 1 then insert into mn_episode_event(tenant_id,episode_id,state,reason_code,actor) values (t,e,'CLOSED','OK','fixture'); end if;"
            + " for k in 1..((i / 3) % 9) loop m := gen_random_uuid(); insert into mn_service_event(tenant_id,event_id,episode_id,service_code,visit_ref,newborn_id,outcome,event_time,actor) values (t,m,e,(array['ANC_VISIT','ANC_VISIT','ANC_VISIT','ANC_VISIT','DELIVERY','POSTNATAL_MOTHER','POSTNATAL_NEWBORN','ANC_VISIT'])[k],'visit:'||i||'-'||k,"
            + " case when k = 7 then md5('child'||(i % 70)||t)::uuid end,case k when 5 then (array['LIVE_BIRTH','STILLBIRTH'])[1 + (i % 4 = 0)::int] when 6 then (array['SEEN','MATERNAL_DEATH'])[1 + i % 2] when 7 then (array['SEEN','NEONATAL_DEATH'])[1 + (i % 5 < 3)::int] else 'ATTENDED' end,at,'fixture');"
            + " if random() < 0.9 then insert into mn_service_verification(tenant_id,event_id,decision,reason_code,actor) values (t,m,case when random() < 0.9 then 'VERIFIED' else 'REJECTED' end,'OK','fixture'); end if; exit when k = 8; end loop;"
            + " if i % 5 = 0 then insert into mn_newborn_link(tenant_id,link_id,episode_id,newborn_id,evidence_ref,proposed_by) values (t,r,e,r,'evidence:x','fixture'); if i % 2 = 0 then insert into mn_newborn_link_review(tenant_id,link_id,decision,reason_code,actor) values (t,r,'VERIFIED','OK','fixture'); end if; end if;"
            + " if i % 7 = 0 then insert into mn_referral(tenant_id,referral_id,episode_id,reason_code,destination_ref,actor) values (t,gen_random_uuid(),e,'DANGER_SIGN','facility:x','fixture'); end if;");
        for (String scope : List.of("tenant", a)) {
            var in = maternal.list(person("midwife", "maternal_health", scope)).stream().filter(v -> List.of("APPROVED", "CLOSED").contains(v.state())).toList();
            var report = maternal.report(person("maternal_officer", "maternal_health", scope));
            Map<String, Long> n = new LinkedHashMap<>();
            for (String k : List.of("EPISODES_APPROVED", "ANC_AT_LEAST_ONE", "ANC_AT_LEAST_FOUR", "DELIVERIES_VERIFIED", "LIVE_BIRTHS", "STILLBIRTHS", "POSTNATAL_MOTHERS_SEEN", "POSTNATAL_NEWBORNS_SEEN", "MATERNAL_DEATHS", "NEONATAL_DEATHS")) n.put(k, 0L);
            Set<UUID> mothers = new HashSet<>(), newborns = new HashSet<>();
            for (var v : in) {
                var ok = v.events().stream().filter(e -> "VERIFIED".equals(e.verification())).toList();
                long anc = count(ok, e -> e.serviceCode().equals("ANC_VISIT"));
                n.merge("EPISODES_APPROVED", 1L, Long::sum); n.merge("ANC_AT_LEAST_ONE", anc >= 1 ? 1L : 0, Long::sum); n.merge("ANC_AT_LEAST_FOUR", anc >= 4 ? 1L : 0, Long::sum);
                n.merge("DELIVERIES_VERIFIED", ok.stream().anyMatch(e -> e.serviceCode().equals("DELIVERY")) ? 1L : 0, Long::sum);
                n.merge("LIVE_BIRTHS", count(ok, e -> e.outcome().equals("LIVE_BIRTH")), Long::sum); n.merge("STILLBIRTHS", count(ok, e -> e.outcome().equals("STILLBIRTH")), Long::sum);
                n.merge("POSTNATAL_MOTHERS_SEEN", ok.stream().anyMatch(e -> e.serviceCode().equals("POSTNATAL_MOTHER")) ? 1L : 0, Long::sum);
                n.merge("POSTNATAL_NEWBORNS_SEEN", ok.stream().filter(e -> e.serviceCode().equals("POSTNATAL_NEWBORN")).map(e -> e.newbornId()).distinct().count(), Long::sum);
                for (var e : ok) { if (e.outcome().equals("MATERNAL_DEATH")) mothers.add(v.motherId()); if (e.outcome().equals("NEONATAL_DEATH")) newborns.add(e.newbornId()); }
            }
            n.put("MATERNAL_DEATHS", (long) mothers.size()); n.put("NEONATAL_DEATHS", (long) newborns.size());
            assertEquals(n.entrySet().stream().map(e -> MaternalService.cell(e.getKey(), e.getValue())).toList(), report.indicators());
            assertEquals(in.stream().mapToLong(v -> count(v.events(), e -> e.verification() == null)).sum(), report.unverifiedEvents());
            assertEquals(in.stream().mapToLong(v -> count(v.newbornLinks(), l -> l.review() == null)).sum(), report.unverifiedNewbornLinks());
            assertEquals(in.stream().mapToLong(v -> v.referrals().size()).sum(), report.referrals());
            assertEquals(count(in, v -> v.expectedDelivery() == null), report.expectedDeliveryUnknown());
            assertTrue(report.unverifiedEvents() > 0 && report.unverifiedNewbornLinks() > 0 && n.get("NEONATAL_DEATHS") > 0);
        }
    }

    @Test
    void child_health_figures_equal_the_children_one_by_one() {
        adminSql("do $$ declare t uuid := '" + t + "'; s uuid := gen_random_uuid(); begin insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (t,s,'Invented','v1','fixture');"
            + " insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (t,s,'PENTA',1,42,null,42,14),(t,s,'PENTA',2,70,28,28,14); insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (t,s,'APPROVED','fixture','approval:x'); end $$");
        fill(" if i % 3 <> 0 then insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (t,r,'Invented','Child',current_date - i,'female','X','fixture');"
            + " if i % 2 = 0 then insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by) select t,gen_random_uuid(),r,s.schedule_id,'PENTA',1,now() - make_interval(days => i / 2),'facility:x','ADMINISTERED','evidence:x','fixture' from imm_schedule s where s.tenant_id=t; end if; end if;"
            + " insert into ch_child(tenant_id,child_id,family_name,given_name,birth_date,gender,family_key,area_code,immunisation_person_id,created_by,created_at) values (t,e,'Invented','Child',(current_date - interval '60 months')::date + (i - 120) * case when i % 2 = 0 then 1 else 5 end,'female','X',(array['AREA-1','AREA-2'])[1 + i % 2],case when i % 3 <> 0 then r end,'fixture',at);"
            + " for k in 1..(i % 4) loop m := gen_random_uuid(); insert into ch_measurement(tenant_id,measurement_id,child_id,measurement_code,measurement,unit,measurement_method,source_evidence,measured_on,age_at_event_months,actor) values (t,m,e,'WEIGHT',9,'kg','SCALE','evidence:x',current_date - (i * k) % 500,56 + (i + k) % 8,'fixture');"
            + " if random() < 0.8 then insert into ch_measurement_verification(tenant_id,measurement_id,decision,reason_code,actor) values (t,m,case when random() < 0.8 then 'VERIFIED' else 'REJECTED' end,'OK','fixture'); end if; end loop;");
        Principal p = person("child_health_officer", "child_health_programme", "tenant");
        LocalDate start = TODAY.minusYears(1);
        for (String area : Arrays.asList(null, "AREA-1")) {
            var in = children.list(p, null, null, null, null).items().stream().filter(c -> area == null || c.areaCode().equals(area)).toList();
            var report = children.report(p, null, null, area, null);
            Map<String, Long> got = new HashMap<>(); report.cells().forEach(c -> got.put(c.indicator(), c.value()));
            assertEquals(in.size(), got.get("CHILDREN_REGISTERED"));
            assertEquals(count(in, c -> ChildHealthRules.ageMonths(c.birthDate(), TODAY) < 60), got.get("CHILDREN_UNDER_FIVE"));
            assertEquals(count(in, c -> c.measurements().stream().anyMatch(m -> "VERIFIED".equals(m.verification()) && !m.measuredOn().isBefore(start) && !m.measuredOn().isAfter(TODAY) && m.ageAtEventMonths() < 60)), got.get("CHILDREN_SCREENED"));
            assertEquals(count(in, c -> c.immunisation().overdue() > 0), got.get("IMMUNISATION_OVERDUE"));
            assertEquals(in.stream().mapToLong(c -> count(c.measurements(), m -> m.verification() == null)).sum(), report.unverifiedMeasurements());
        }
    }

    @Test
    void tropical_disease_figures_and_the_list_equal_the_cohorts_one_by_one() {
        fill(" if i = 1 then insert into ntd_programme(tenant_id,programme_id,pack_id,indicator_version,activated_by) values (t,md5('p'||t)::uuid,pk,'v1','fixture'); end if;"
            + " if i <= 8 then insert into ntd_cohort(tenant_id,cohort_id,programme_id,kind,cohort_ref,area_code,age_band,sex,reference_year,registered_by) values (t,md5('c'||(i % 8)||t)::uuid,md5('p'||t)::uuid,case when i % 2 = 0 then 'CASE' else 'INTERVENTION' end,'C-'||i,'AREA','all','all',2026,'fixture');"
            + " insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (t,'ntd',md5('c'||(i % 8)||t)::uuid,case when i % 8 < 4 then a else b end,'fixture'); end if;"
            + episode("'B65'") + " if i > 8 then insert into ntd_case(tenant_id,case_id,cohort_id,episode_id,linked_by) values (t,r,md5('c'||(2 * (i % 4))||t)::uuid,e,'fixture'); m := gen_random_uuid();"
            + " insert into ntd_event(tenant_id,event_id,cohort_id,kind,people_count,event_ref,occurred_on,recorded_by) values (t,m,md5('c'||(1 + 2 * (i % 4))||t)::uuid,(array['SCREENED','TREATED','REFUSED'])[1 + i % 3],i,'event:'||i,current_date - 1,'fixture');"
            + " if i % 5 <> 0 then insert into ntd_event_review(tenant_id,review_id,event_id,decision,reason_code,reviewer) values (t,gen_random_uuid(),m,case when i % 4 = 0 then 'REJECTED' else 'VERIFIED' end,'OK','fixture'); end if; end if;");
        for (String scope : List.of("tenant", a)) {
            Principal p = person("ntd_officer", "ntd_programme", scope);
            var full = ntd.detail(p, ntd.list(p).getFirst().programmeId());
            var cases = full.cohorts().stream().flatMap(c -> c.cases().stream()).toList();
            var events = full.cohorts().stream().flatMap(c -> c.events().stream()).toList();
            var row = ntd.report(p).programmes().getFirst();
            assertEquals(count(cases, k -> k.stillConfirmed()), row.confirmedCases());
            assertEquals(count(cases, k -> !k.stillConfirmed()), row.linkedNoLongerConfirmed());
            assertEquals(count(events, e -> e.review() == null), row.unverifiedEvents());
            assertEquals(count(events, e -> "REJECTED".equals(e.review())), row.rejectedEvents());
            assertEquals(events.stream().filter(e -> e.kind().equals("TREATED") && "VERIFIED".equals(e.review())).mapToLong(e -> e.peopleCount()).sum(), row.verifiedTreated());
            assertTrue(row.verifiedTreated() > 0 && row.linkedNoLongerConfirmed() > 0);
            var light = ntd.list(p).getFirst();
            assertEquals(full.cohorts().stream().map(c -> List.of(c.cohortId(), c.verifiedTreated())).toList(), light.cohorts().stream().map(c -> List.of(c.cohortId(), c.verifiedTreated())).toList());
        }
    }

    private String adminText(String sql, Object... args) {
        try (var c = admin(); var s = c.prepareStatement(sql)) { for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]); var r = s.executeQuery(); r.next(); return r.getString(1); }
        catch (java.sql.SQLException ex) { throw new IllegalStateException(ex); }
    }
}
