package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How well a candidate fits a role, worked out from what is on record and nothing else.
 *
 * <p>The score is out of 100 and only counts the parts the role actually asks about: a role with no
 * must-have skills is not marked down for that. Every part comes with a plain reason, so a recruiter
 * can see why someone ranked where they did, and anything the person should check (a permit that is
 * running out, no location on record) is a warning beside the score and not hidden in it.
 *
 * <p>It never looks at who a person is: no age, gender, race, ID number or marital status is used,
 * because none is collected.
 */
public final class RecAgencyMatchMath {

    static final int W_MUST = 45, W_NICE = 10, W_EXPERIENCE = 15, W_LOCATION = 15, W_AVAILABILITY = 10, W_PAY = 5, W_QUALIFICATION = 10;

    private static final Map<String, Integer> NOTICE_DAYS = Map.of(
            "IMMEDIATE", 0, "ONE_WEEK", 7, "TWO_WEEKS", 14, "ONE_MONTH", 30, "TWO_MONTHS", 60, "THREE_MONTHS_PLUS", 90);

    private RecAgencyMatchMath() {}

    public record RoleFacts(String mustHaveSkills, String niceToHaveSkills, Integer minExperienceYears, String province,
                            String location, String workArrangement, BigDecimal salaryMax, String salaryPeriod,
                            LocalDate targetStartDate, boolean foreignNationalsConsidered, String minQualification) {
        public RoleFacts(String mustHaveSkills, String niceToHaveSkills, Integer minExperienceYears, String province, String location,
                         String workArrangement, BigDecimal salaryMax, String salaryPeriod, LocalDate targetStartDate, boolean foreignNationalsConsidered) {
            this(mustHaveSkills, niceToHaveSkills, minExperienceYears, province, location, workArrangement, salaryMax, salaryPeriod,
                    targetStartDate, foreignNationalsConsidered, null);
        }
    }

    public record CandidateFacts(String skills, Integer yearsExperience, String city, String province, boolean willingToRelocate,
                                 String noticePeriod, BigDecimal expectedSalaryPerMonth, String workAuthorisation,
                                 LocalDate workPermitExpiresOn, String highestQualification) {
        public CandidateFacts(String skills, Integer yearsExperience, String city, String province, boolean willingToRelocate, String noticePeriod,
                              BigDecimal expectedSalaryPerMonth, String workAuthorisation, LocalDate workPermitExpiresOn) {
            this(skills, yearsExperience, city, province, willingToRelocate, noticePeriod, expectedSalaryPerMonth, workAuthorisation, workPermitExpiresOn, null);
        }
    }

    public record Match(int score, boolean scored, List<String> matchedMust, List<String> missingMust,
                        List<String> matchedNice, List<String> reasons, List<String> warnings) {}

    /** True when the role says enough for a match to mean anything. */
    public static boolean hasCriteria(RoleFacts r) {
        return !RecAgencySkills.parse(r.mustHaveSkills()).isEmpty() || !RecAgencySkills.parse(r.niceToHaveSkills()).isEmpty()
                || r.minExperienceYears() != null || r.targetStartDate() != null || monthlyMax(r) != null
                || RecAgencyQualifications.level(r.minQualification()) > 0 || !isBlank(r.province()) || !isBlank(r.location()) || "REMOTE".equals(r.workArrangement());
    }

    public static Match match(RoleFacts r, CandidateFacts c, LocalDate today) {
        double earned = 0;
        int possible = 0;
        List<String> reasons = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> matchedMust = new ArrayList<>();
        List<String> missingMust = new ArrayList<>();
        List<String> matchedNice = new ArrayList<>();

        List<String> candidateSkills = RecAgencySkills.parse(c.skills());

        List<String> must = RecAgencySkills.parse(r.mustHaveSkills());
        if (!must.isEmpty()) {
            for (String need : must) (hasSkill(candidateSkills, need) ? matchedMust : missingMust).add(need);
            possible += W_MUST;
            earned += W_MUST * (matchedMust.size() / (double) must.size());
            reasons.add("Has " + matchedMust.size() + " of " + must.size() + " must-have skills"
                    + (missingMust.isEmpty() ? "" : " (missing " + String.join(", ", missingMust) + ")"));
            if (candidateSkills.isEmpty()) warnings.add("No skills recorded");
        }

        List<String> nice = RecAgencySkills.parse(r.niceToHaveSkills());
        if (!nice.isEmpty()) {
            for (String want : nice) if (hasSkill(candidateSkills, want)) matchedNice.add(want);
            possible += W_NICE;
            earned += W_NICE * (matchedNice.size() / (double) nice.size());
            if (!matchedNice.isEmpty()) reasons.add("Also has " + String.join(", ", matchedNice));
        }

        if (r.minExperienceYears() != null) {
            possible += W_EXPERIENCE;
            if (c.yearsExperience() == null) {
                warnings.add("Years of experience not recorded");
            } else if (c.yearsExperience() >= r.minExperienceYears()) {
                earned += W_EXPERIENCE;
                reasons.add(c.yearsExperience() + " years' experience (needs " + r.minExperienceYears() + ")");
            } else {
                earned += W_EXPERIENCE * (c.yearsExperience() / (double) Math.max(1, r.minExperienceYears()));
                reasons.add(c.yearsExperience() + " years' experience, the role asks for " + r.minExperienceYears());
            }
        }

        int neededLevel = RecAgencyQualifications.level(r.minQualification());
        if (neededLevel > 0) {
            possible += W_QUALIFICATION;
            int haveLevel = RecAgencyQualifications.level(c.highestQualification());
            if (haveLevel == 0) {
                warnings.add(isBlank(c.highestQualification()) ? "Qualification not recorded" : "Qualification could not be read, check the CV");
            } else if (haveLevel >= neededLevel) {
                earned += W_QUALIFICATION;
                reasons.add("Qualification meets the minimum (" + RecAgencyQualifications.label(neededLevel) + ")");
            } else if (haveLevel == neededLevel - 1) {
                earned += W_QUALIFICATION * 0.5;
                reasons.add("Qualification is one level below the minimum (has " + RecAgencyQualifications.label(haveLevel) + ", needs " + RecAgencyQualifications.label(neededLevel) + ")");
            } else {
                reasons.add("Qualification is below the minimum (has " + RecAgencyQualifications.label(haveLevel) + ", needs " + RecAgencyQualifications.label(neededLevel) + ")");
            }
        }

        boolean remote = "REMOTE".equals(r.workArrangement());
        if (remote || !isBlank(r.province()) || !isBlank(r.location())) {
            possible += W_LOCATION;
            if (remote) {
                earned += W_LOCATION;
                reasons.add("Remote role, location does not matter");
            } else if (isBlank(c.city()) && isBlank(c.province())) {
                warnings.add("Where they live is not recorded");
            } else if (!isBlank(c.city()) && !isBlank(r.location()) && lower(r.location()).contains(lower(c.city()))) {
                earned += W_LOCATION;
                reasons.add("Lives in " + c.city().trim());
            } else if (!isBlank(c.province()) && !isBlank(r.province()) && c.province().equalsIgnoreCase(r.province())) {
                earned += W_LOCATION * 0.8;
                reasons.add("Lives in " + c.province().trim() + ", the same province");
            } else if (c.willingToRelocate()) {
                earned += W_LOCATION * 0.5;
                reasons.add("Does not live nearby but is willing to relocate");
            } else {
                reasons.add("Lives elsewhere and has not said they would relocate");
            }
        }

        if (r.targetStartDate() != null) {
            possible += W_AVAILABILITY;
            Integer notice = NOTICE_DAYS.get(c.noticePeriod());
            if (notice == null) {
                warnings.add("Notice period not recorded");
            } else {
                long daysAway = Math.max(0, ChronoUnit.DAYS.between(today, r.targetStartDate()));
                if (notice <= daysAway) {
                    earned += W_AVAILABILITY;
                    reasons.add("Can start in time");
                } else {
                    earned += W_AVAILABILITY * Math.max(0, 1 - (notice - daysAway) / 60.0);
                    reasons.add("Needs about " + (notice - daysAway) + " days longer than the start date allows");
                }
            }
        }

        BigDecimal max = monthlyMax(r);
        if (max != null && c.expectedSalaryPerMonth() != null) {
            possible += W_PAY;
            int cmp = c.expectedSalaryPerMonth().compareTo(max);
            if (cmp <= 0) {
                earned += W_PAY;
                reasons.add("Expected pay is within the role's range");
            } else if (c.expectedSalaryPerMonth().compareTo(max.multiply(new BigDecimal("1.10"))) <= 0) {
                earned += W_PAY * 0.5;
                warnings.add("Expects slightly more than the role pays");
            } else {
                warnings.add("Expects more than the role pays");
            }
        }

        addRightToWorkWarnings(r, c, today, warnings);

        boolean scored = possible > 0;
        int score = scored ? (int) Math.round(earned / possible * 100) : 0;
        return new Match(score, scored, matchedMust, missingMust, matchedNice, reasons, warnings);
    }

    private static void addRightToWorkWarnings(RoleFacts r, CandidateFacts c, LocalDate today, List<String> warnings) {
        if ("NEEDS_PERMIT".equals(c.workAuthorisation())) {
            warnings.add(r.foreignNationalsConsidered()
                    ? "Needs a work permit before starting"
                    : "Needs a work permit and this role is not open to non-citizens");
        }
        if ("WORK_PERMIT".equals(c.workAuthorisation()) && c.workPermitExpiresOn() != null) {
            if (c.workPermitExpiresOn().isBefore(today)) {
                warnings.add("Work permit expired on " + c.workPermitExpiresOn());
            } else if (c.workPermitExpiresOn().isBefore(today.plusDays(90))) {
                warnings.add("Work permit ends on " + c.workPermitExpiresOn());
            }
        }
        if (isBlank(c.workAuthorisation())) warnings.add("Right to work not recorded");
    }

    /** A skill counts as matched when the two names mean the same ("MS Excel" and "Excel", "JS" and "JavaScript"), or one contains the other (3 letters or more). */
    static boolean hasSkill(List<String> candidateSkills, String needed) {
        String n = lower(needed);
        for (String have : candidateSkills) {
            String h = lower(have);
            if (RecAgencySkills.sameSkill(have, needed)) return true;
            if (h.equals(n)) return true;
            if (n.length() >= 3 && h.contains(n)) return true;
            if (h.length() >= 3 && n.contains(h)) return true;
        }
        return false;
    }

    /** The most the role pays, per month, or null when unknown or paid by the hour. */
    static BigDecimal monthlyMax(RoleFacts r) {
        if (r.salaryMax() == null) return null;
        return switch (r.salaryPeriod() == null ? "MONTH" : r.salaryPeriod()) {
            case "YEAR" -> r.salaryMax().divide(new BigDecimal("12"), 2, java.math.RoundingMode.HALF_UP);
            case "HOUR" -> null;
            default -> r.salaryMax();
        };
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
    private static String lower(String s) { return s.trim().toLowerCase(Locale.ROOT); }
}
