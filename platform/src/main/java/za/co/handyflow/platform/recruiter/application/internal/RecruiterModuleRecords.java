package za.co.handyflow.platform.recruiter.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class RecruiterModuleRecords extends SqlModuleRecords {

    RecruiterModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "recruiter",
                records("jobs", "rec_jobs"), records("applicants", "rec_applicants"), records("interviews", "rec_interviews"));
    }
}
