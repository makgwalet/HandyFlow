package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class RecruitmentAgencyModuleRecords extends SqlModuleRecords {

    RecruitmentAgencyModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "recruitmentagency",
                records("clients", "reca_agency_clients"), records("candidates", "reca_candidates"), records("placements", "reca_placements"));
    }
}
