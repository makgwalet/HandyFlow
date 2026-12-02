package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.LocalDate;
import java.util.UUID;

/** Everything about a role beyond its title, pay range and place: what a candidate and a recruiter need to know to say yes or no. */
public record RecAgencyRequisitionBrief(
        String requirements, String mustHaveSkills, String niceToHaveSkills, Integer minExperienceYears,
        String minQualification, String salaryPeriod, String benefits, String workArrangement, String province,
        Integer contractMonths, int headcount, UUID hiringContactId, LocalDate closingDate, Integer probationMonths,
        String reportsTo, String workHours, boolean designatedGroupPreference, String eeStatement,
        String inherentRequirements, String vettingChecks, boolean foreignNationalsConsidered) {}
