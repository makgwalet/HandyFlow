package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** Somebody who worked on a job, a candidate, a client or a placement in the month. Rights alone, or only looking, do not take a seat. */
@Component
class RecruitmentAgencyUsageMeter extends SqlUsageMeter {

    RecruitmentAgencyUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "recruitmentagency", "recruiter", "recruiters", true, """
                SELECT DISTINCT w.who FROM (
                  SELECT created_by AS who FROM reca_applications WHERE tenant_id = :tenant AND created_at >= :from AND created_at < :to
                  UNION SELECT submitted_by FROM reca_placements WHERE tenant_id = :tenant AND submitted_at >= :from AND submitted_at < :to
                  UNION SELECT h.changed_by FROM reca_placement_stage_history h JOIN reca_placements p ON p.id = h.placement_id WHERE p.tenant_id = :tenant AND h.changed_at >= :from AND h.changed_at < :to
                  UNION SELECT created_by FROM reca_interviews WHERE tenant_id = :tenant AND created_at >= :from AND created_at < :to
                  UNION SELECT created_by FROM reca_client_interactions WHERE tenant_id = :tenant AND created_at >= :from AND created_at < :to
                  UNION SELECT created_by FROM reca_candidate_messages WHERE tenant_id = :tenant AND created_at >= :from AND created_at < :to
                  UNION SELECT recorded_by FROM reca_assessments WHERE tenant_id = :tenant AND created_at >= :from AND created_at < :to) w
                  JOIN users u ON u.id = w.who AND u.tenant_id = :tenant
                """);
    }
}
