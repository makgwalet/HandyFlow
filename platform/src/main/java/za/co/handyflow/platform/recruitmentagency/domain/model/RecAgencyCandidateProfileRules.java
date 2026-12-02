package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Rules for the candidate profile: what may be saved, how complete a profile is, and what a recruiter should be warned about
 * before submitting someone. Nothing here asks for ID number, age, race, gender or marital status: the agency does not need them to
 * match a candidate, and holding them without need goes against POPIA's rule of collecting no more than necessary.
 */
public final class RecAgencyCandidateProfileRules {

    private RecAgencyCandidateProfileRules() {}

    public static final Set<String> NOTICE_PERIODS = Set.of("IMMEDIATE", "ONE_WEEK", "TWO_WEEKS", "ONE_MONTH", "TWO_MONTHS", "THREE_MONTHS_PLUS");
    public static final Set<String> WORK_AUTHORISATIONS = Set.of("SA_CITIZEN", "PERMANENT_RESIDENT", "WORK_PERMIT", "NEEDS_PERMIT");
    public static final int PERMIT_WARNING_DAYS = 90;

    public record Completeness(int pct, List<String> missing) {}

    public static void validate(String status, String noticePeriod, String workAuthorisation, LocalDate permitExpiresOn,
                                BigDecimal expectedSalary, Integer yearsExperience, String linkedinUrl) {
        if ("ERASED".equals(status)) {
            throw new HandyFlowException("This candidate's details have been erased and cannot be changed", HttpStatus.CONFLICT, "CANDIDATE_ERASED");
        }
        if (noticePeriod != null && !noticePeriod.isBlank() && !NOTICE_PERIODS.contains(noticePeriod)) {
            throw new HandyFlowException("Choose a notice period from the list", HttpStatus.BAD_REQUEST, "INVALID_NOTICE_PERIOD");
        }
        if (workAuthorisation != null && !workAuthorisation.isBlank() && !WORK_AUTHORISATIONS.contains(workAuthorisation)) {
            throw new HandyFlowException("Choose a work authorisation from the list", HttpStatus.BAD_REQUEST, "INVALID_WORK_AUTHORISATION");
        }
        if (permitExpiresOn != null && !"WORK_PERMIT".equals(workAuthorisation)) {
            throw new HandyFlowException("A permit expiry date only applies when the candidate holds a work permit", HttpStatus.BAD_REQUEST, "PERMIT_DATE_NOT_APPLICABLE");
        }
        if (expectedSalary != null && expectedSalary.signum() < 0) {
            throw new HandyFlowException("Expected salary cannot be negative", HttpStatus.BAD_REQUEST, "INVALID_EXPECTED_SALARY");
        }
        if (yearsExperience != null && (yearsExperience < 0 || yearsExperience > 60)) {
            throw new HandyFlowException("Years of experience must be between 0 and 60", HttpStatus.BAD_REQUEST, "INVALID_EXPERIENCE");
        }
        if (linkedinUrl != null && linkedinUrl.length() > 255) {
            throw new HandyFlowException("That link is too long", HttpStatus.BAD_REQUEST, "INVALID_LINK");
        }
    }

    /** What is still missing for a recruiter to judge this person without opening the CV. */
    public static Completeness completeness(boolean hasContact, boolean hasLocation, boolean hasTitle, boolean hasSkills,
                                            boolean hasExperience, boolean hasQualification, boolean hasNotice,
                                            boolean hasExpectedSalary, boolean hasWorkAuthorisation, boolean hasCv) {
        List<String> missing = new ArrayList<>();
        if (!hasContact) missing.add("Phone or email");
        if (!hasLocation) missing.add("Where they live");
        if (!hasTitle) missing.add("Current or last job title");
        if (!hasSkills) missing.add("Skills");
        if (!hasExperience) missing.add("Years of experience");
        if (!hasQualification) missing.add("Highest qualification");
        if (!hasNotice) missing.add("Notice period");
        if (!hasExpectedSalary) missing.add("Expected salary");
        if (!hasWorkAuthorisation) missing.add("Right to work in South Africa");
        if (!hasCv) missing.add("CV");
        int total = 10;
        return new Completeness((int) Math.round((total - missing.size()) * 100.0 / total), List.copyOf(missing));
    }

    /** Things to settle before this person goes to a client. Information for the recruiter, not a bar on saving. */
    public static List<String> warnings(String workAuthorisation, LocalDate permitExpiresOn, LocalDate today) {
        List<String> out = new ArrayList<>();
        if ("NEEDS_PERMIT".equals(workAuthorisation)) {
            out.add("Does not yet have the right to work in South Africa. Settle with the client whether they can employ and sponsor this person before submitting.");
        }
        if ("WORK_PERMIT".equals(workAuthorisation)) {
            if (permitExpiresOn == null) {
                out.add("Holds a work permit but no expiry date is recorded.");
            } else if (permitExpiresOn.isBefore(today)) {
                out.add("Work permit expired on " + permitExpiresOn + ". They cannot work until it is renewed.");
            } else {
                long left = ChronoUnit.DAYS.between(today, permitExpiresOn);
                if (left <= PERMIT_WARNING_DAYS) out.add("Work permit expires in " + left + " day" + (left == 1 ? "" : "s") + " (" + permitExpiresOn + ").");
            }
        }
        return out;
    }
}
