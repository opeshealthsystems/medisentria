package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.patients.PatientIdentityService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.SignalView;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-05: checks a case's person reference against the patient register, so one person written two ways is not counted twice and an unknown reference is visible.
 * It only informs: a case is never refused or merged because of it. The register's names and identifiers are not shown to surveillance users, only whether the person is known.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PersonCheckService {
    public record RelatedCase(UUID signalId, String conditionCode, Instant eventTime, UUID episodeId) {}
    /** sameEpisodeAdvised: another case of the same condition for this person is not in this case's episode. */
    public record PersonCheck(String status, List<RelatedCase> writtenDifferently, boolean sameEpisodeAdvised) {}

    private final JdbcTemplate db;
    private final SurveillanceService surveillance;
    private final PatientIdentityService patients;
    public PersonCheckService(JdbcTemplate db, SurveillanceService surveillance, PatientIdentityService patients) { this.db = db; this.surveillance = surveillance; this.patients = patients; }

    @Transactional(readOnly = true)
    public PersonCheck check(Principal p, UUID signalId) {
        SignalView s = surveillance.signalDetail(p, signalId); // permission and facility scope
        var r = patients.resolve(p, s.patientLink());
        if (!r.status().equals("REGISTERED")) return new PersonCheck(r.status(), List.of(), false);
        List<RelatedCase> related = new ArrayList<>();
        for (UUID id : db.queryForList("select signal_id from case_signal where tenant_id=? and patient_link = any(?::text[]) and patient_link<>? order by event_time desc, signal_id limit 50", UUID.class,
                p.scope().tenantId(), r.aliases().toArray(String[]::new), s.patientLink())) {
            surveillance.visibleSignal(p, id).filter(x -> !x.state().equals("RETRACTED")).ifPresent(x -> related.add(new RelatedCase(x.signalId(), x.conditionCode(), x.eventTime(), x.episodeId())));
        }
        return new PersonCheck("REGISTERED", related, related.stream().anyMatch(x -> x.conditionCode().equals(s.conditionCode()) && (s.episodeId() == null || !s.episodeId().equals(x.episodeId()))));
    }
}
