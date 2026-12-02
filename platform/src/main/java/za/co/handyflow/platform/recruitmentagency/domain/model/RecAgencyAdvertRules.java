package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Checks a role before it is advertised: is it complete enough that nobody has to ask the basics, and is the wording clear of the
 * things South African law does not allow in a job advert?
 * <p>
 * This is a word-and-field checker, not legal advice. It catches the common, well-known problems (the Employment Equity Act's unfair
 * discrimination grounds, an advert that shuts out everyone outside a designated group, HIV and medical testing, fees charged to work
 * seekers under the Employment Services Act) and explains each. It will miss things, and it will sometimes flag innocent wording, so a
 * flagged advert can still be saved once a person confirms the wording, and that confirmation is recorded.
 */
public final class RecAgencyAdvertRules {

    private RecAgencyAdvertRules() {}

    public static final Set<String> SALARY_PERIODS = Set.of("MONTH", "YEAR", "HOUR");
    public static final Set<String> WORK_ARRANGEMENTS = Set.of("ONSITE", "HYBRID", "REMOTE");
    public static final Set<String> EMPLOYMENT_TYPES = Set.of("PERMANENT", "CONTRACT", "TEMP");

    /** Suggested equity wording: encourages designated groups without closing the door on anyone else. */
    public static final String SUGGESTED_EE_STATEMENT =
            "The client is an equal opportunity employer. Its employment equity plan will be taken into account in making this appointment, "
            + "and suitably qualified candidates from designated groups are encouraged to apply.";

    public record Finding(String level, String field, String text) {} // BLOCK | WARN | INFO

    public record AdvertCheck(boolean hasBlocks, List<Finding> findings, int readinessPct, List<String> missing) {}

    /** The role as it will read. Free text fields are scanned; the rest feed the completeness check. */
    public record Advert(String title, String description, String requirements, String mustHaveSkills, String niceToHaveSkills,
                         String benefits, String candidateSummary, String eeStatement, String inherentRequirements, String vettingChecks,
                         String employmentType, BigDecimal salaryMin, BigDecimal salaryMax, Integer contractMonths, int headcount,
                         String workArrangement, String location, boolean hasHiringContact, LocalDate closingDate, LocalDate targetStartDate,
                         Integer minExperienceYears, String minQualification, String workHours, boolean designatedGroupPreference,
                         boolean foreignNationalsConsidered, boolean agencyHasRegistrationNumber) {}

    // ── Saving rules (plain mistakes, not law) ───────────────────────────────

    public static void validate(String employmentType, BigDecimal salaryMin, BigDecimal salaryMax, String salaryPeriod,
                                String workArrangement, Integer contractMonths, int headcount, Integer probationMonths) {
        if (employmentType != null && !employmentType.isBlank() && !EMPLOYMENT_TYPES.contains(employmentType)) {
            throw bad("Choose permanent, contract or temporary", "INVALID_EMPLOYMENT_TYPE");
        }
        if (salaryPeriod != null && !salaryPeriod.isBlank() && !SALARY_PERIODS.contains(salaryPeriod)) {
            throw bad("Choose whether the pay is per month, per year or per hour", "INVALID_SALARY_PERIOD");
        }
        if (workArrangement != null && !workArrangement.isBlank() && !WORK_ARRANGEMENTS.contains(workArrangement)) {
            throw bad("Choose on-site, hybrid or remote", "INVALID_WORK_ARRANGEMENT");
        }
        if ((salaryMin != null && salaryMin.signum() < 0) || (salaryMax != null && salaryMax.signum() < 0)) {
            throw bad("Pay cannot be negative", "INVALID_SALARY");
        }
        if (salaryMin != null && salaryMax != null && salaryMin.compareTo(salaryMax) > 0) {
            throw bad("The lowest pay is higher than the highest pay", "SALARY_RANGE");
        }
        if (headcount < 1) {
            throw bad("A role needs at least one position", "INVALID_HEADCOUNT");
        }
        boolean fixedTerm = employmentType != null && !employmentType.isBlank() && !"PERMANENT".equals(employmentType);
        if (fixedTerm && (contractMonths == null || contractMonths < 1)) {
            throw bad("Say how many months a contract or temporary role runs", "CONTRACT_LENGTH_REQUIRED");
        }
        if (!fixedTerm && contractMonths != null) {
            throw bad("A contract length only applies to contract or temporary roles", "CONTRACT_LENGTH_NOT_APPLICABLE");
        }
        if (probationMonths != null && (probationMonths < 0 || probationMonths > 12)) {
            throw bad("Probation must be between 0 and 12 months", "INVALID_PROBATION");
        }
    }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }

    /** The first thing in a title or description that may not be said, for the older create/edit calls that carry no confirmation. */
    public static Optional<Finding> firstBlock(String title, String description) {
        for (String text : new String[]{title, description}) {
            if (text == null || text.isBlank()) continue;
            for (TextRule r : TEXT_RULES) {
                if ("BLOCK".equals(r.level()) && r.pattern().matcher(text).find()) return Optional.of(new Finding("BLOCK", "text", r.text()));
            }
        }
        return Optional.empty();
    }

    // ── The check ────────────────────────────────────────────────────────────

    private record TextRule(String level, Pattern pattern, String text) {
        TextRule(String level, String regex, String text) {
            this(level, Pattern.compile(regex, Pattern.CASE_INSENSITIVE), text);
        }
    }

    private static final List<TextRule> TEXT_RULES = List.of(
        new TextRule("BLOCK",
            "\\bonly\\s+(affirmative[- ]action|aa|ee|employment equity|designated)\\b|\\b(aa|ee|affirmative[- ]action)\\s*(candidates?|applicants?)\\s+only\\b|\\bnon[- ]?(aa|ee)\\b.{0,40}\\b(will not|won'?t|cannot|not)\\b",
            "Saying only affirmative-action candidates will be considered can be unfair discrimination, because it shuts out everyone else. Say the client applies its employment equity plan and encourage designated groups to apply."),
        new TextRule("BLOCK",
            "\\b(only|preferably|preferred|must be)\\s+(an?\\s+)?(black|white|coloured|indian|african|asian)\\b|\\b(black|white|coloured|indian|african|asian)\\s+(only|candidates?|applicants?|males?|females?|men|women|persons?|preferred)\\b",
            "Naming a race in an advert is unfair discrimination unless it is a lawful affirmative-action measure, and even then the advert should not shut anyone out. Describe the job and use the employment equity statement instead."),
        new TextRule("BLOCK",
            "\\b(male|female|man|woman|men|women|gentleman|lady|ladies)\\s+(only|candidates?|applicants?|preferred|required)\\b|\\b(only|preferably|must be an?)\\s+(male|female|man|woman|lady|gentleman)\\b",
            "Asking for a man or a woman is unfair discrimination on the ground of sex or gender unless it is a genuine inherent requirement of the job."),
        new TextRule("BLOCK",
            "\\baged\\s+\\d|\\b(age limit|maximum age|max age|younger than|age between|between the ages|under the age of)\\b",
            "Age limits are unfair discrimination. Ask for the experience the job needs instead."),
        new TextRule("BLOCK",
            "\\b(unmarried|not pregnant|no children|without children|childless)\\b|\\b(single|married)\\s+(candidates?|applicants?|persons?|people|men|women|only)\\b",
            "Marital status, pregnancy and family responsibility are protected grounds. Do not ask for or prefer them."),
        new TextRule("BLOCK",
            "\\b(christian|muslim|jewish|hindu)\\s+(only|candidates?|applicants?|persons?|preferred)\\b|\\bmust be an?\\s+(christian|muslim|jewish|hindu)\\b",
            "Religion is a protected ground. Do not ask for or prefer a faith."),
        new TextRule("BLOCK",
            "\\bhiv\\b",
            "HIV status must not be asked about or tested for. The Employment Equity Act restricts medical and psychological testing."),
        new TextRule("BLOCK",
            "\\b(able[- ]bodied|no disabilit\\w+|not disabled)\\b",
            "Excluding people with disabilities is unfair discrimination. State what the job physically requires instead, in the inherent requirements."),
        new TextRule("BLOCK",
            "\\b(registration|placement|admin(istration)?|processing|application|joining)\\s+fee\\b|\\bcandidates?\\s+(must\\s+|will\\s+|to\\s+)?pay\\b|\\bpay\\s+(a|an|the)\\s+fee\\b",
            "A work seeker may not be charged a fee for employment services (Employment Services Act). Agencies are paid by the client."),
        new TextRule("WARN",
            "\\b(young|youthful|digital native|energetic|fresh graduate|recent graduate)\\b",
            "This can read as an age preference. Describe the skills and experience the job needs instead."),
        new TextRule("WARN",
            "\\b(salesman|salesmen|waitress|chairman|foreman|stewardess|barman|handyman|manpower|policeman)\\b",
            "Use a neutral job title (sales representative, waiter, chairperson, supervisor...)."),
        new TextRule("WARN",
            "\\b(medically fit|physically fit|good health|healthy)\\b",
            "Health or fitness can only be required when it is an inherent requirement of the job. If it is, say what and why under inherent requirements."),
        new TextRule("WARN",
            "\\bsouth african\\s+(citizens?|only)\\b|\\bcitizens?\\s+only\\b|\\bno\\s+foreign(ers| nationals)\\b",
            "Check this with the client. People with a valid work permit can lawfully be employed, and a blanket exclusion can be challenged."),
        new TextRule("WARN",
            "\\b(native speaker|mother[- ]tongue)\\b",
            "A language preference can discriminate indirectly. Ask for fluency in the language the job needs."),
        new TextRule("WARN",
            "\\b(id number|identity number|copy of (your |their )?id)\\b",
            "Do not collect ID numbers at the advert stage. Collect only what is needed to match a candidate (POPIA)."));

    public static AdvertCheck check(Advert a) {
        List<Finding> findings = new ArrayList<>();

        // Wording: every advert-facing field. Inherent requirements are an internal note about the job, scanned only for HIV.
        Map<String, String> advertFields = new LinkedHashMap<>();
        advertFields.put("title", a.title());
        advertFields.put("description", a.description());
        advertFields.put("requirements", a.requirements());
        advertFields.put("mustHaveSkills", a.mustHaveSkills());
        advertFields.put("niceToHaveSkills", a.niceToHaveSkills());
        advertFields.put("benefits", a.benefits());
        advertFields.put("candidateSummary", a.candidateSummary());
        advertFields.put("eeStatement", a.eeStatement());
        for (var e : advertFields.entrySet()) {
            if (e.getValue() == null || e.getValue().isBlank()) continue;
            for (TextRule r : TEXT_RULES) {
                if (r.pattern().matcher(e.getValue()).find()) findings.add(new Finding(r.level(), e.getKey(), r.text()));
            }
        }
        if (a.inherentRequirements() != null) {
            for (TextRule r : TEXT_RULES) {
                if (r.text().contains("HIV") && r.pattern().matcher(a.inherentRequirements()).find()) findings.add(new Finding("BLOCK", "inherentRequirements", r.text()));
            }
        }

        // Equity statement
        if (a.designatedGroupPreference() && isBlank(a.eeStatement())) {
            findings.add(new Finding("WARN", "eeStatement", "The client is applying its employment equity plan, so say so in the advert. Use the suggested wording."));
        }
        if (!a.foreignNationalsConsidered()) {
            findings.add(new Finding("WARN", "foreignNationalsConsidered", "Foreign nationals will not be considered. Confirm the reason with the client: people with a valid work permit can lawfully be employed."));
        }
        if (!isBlank(a.vettingChecks())) {
            findings.add(new Finding("INFO", "vettingChecks", "Tell candidates which checks will be run and why, ask only for checks the job really needs, and get their consent first (POPIA)."));
        }
        if (!a.agencyHasRegistrationNumber()) {
            findings.add(new Finding("WARN", "agency", "Add the agency's private employment agency registration number in Settings. Agencies must be registered under the Employment Services Act."));
        }
        if (a.closingDate() != null && a.closingDate().isBefore(LocalDate.now())) {
            findings.add(new Finding("WARN", "closingDate", "The closing date has already passed."));
        }

        List<String> missing = new ArrayList<>();
        if (isBlank(a.description()) || a.description().trim().length() < 40) missing.add("What the person will do");
        if (isBlank(a.requirements()) && isBlank(a.mustHaveSkills())) missing.add("What the person must have");
        if (a.minExperienceYears() == null && isBlank(a.minQualification())) missing.add("Experience or qualification needed");
        if (a.salaryMin() == null || a.salaryMax() == null) missing.add("Pay range");
        if (isBlank(a.location()) || isBlank(a.workArrangement())) missing.add("Where the work is and whether it is on-site, hybrid or remote");
        if (isBlank(a.employmentType())) missing.add("Permanent, contract or temporary");
        if (a.closingDate() == null && a.targetStartDate() == null) missing.add("Start date or closing date");
        if (isBlank(a.benefits())) missing.add("Benefits");
        if (isBlank(a.workHours())) missing.add("Working hours");
        if (!a.hasHiringContact()) missing.add("Who at the client is hiring");
        int total = 10;
        int pct = (int) Math.round((total - missing.size()) * 100.0 / total);

        boolean blocks = findings.stream().anyMatch(f -> "BLOCK".equals(f.level()));
        return new AdvertCheck(blocks, List.copyOf(findings), pct, List.copyOf(missing));
    }

    /**
     * The text a candidate could read, built from the brief so it always matches it. The client is not named and the pay is left to the
     * recruiter to share, so nothing the client or agency would rather keep private leaks out.
     */
    public static String advertText(Advert a, String agencyName, String peaRegistrationNumber) {
        StringBuilder sb = new StringBuilder();
        sb.append(a.title() == null ? "Vacancy" : a.title().trim()).append('\n');
        List<String> facts = new ArrayList<>();
        if (!isBlank(a.location())) facts.add(a.location().trim());
        if (!isBlank(a.workArrangement())) facts.add(switch (a.workArrangement()) { case "ONSITE" -> "On-site"; case "HYBRID" -> "Hybrid"; default -> "Remote"; });
        if (!isBlank(a.employmentType())) {
            String t = switch (a.employmentType()) { case "PERMANENT" -> "Permanent"; case "CONTRACT" -> "Contract"; default -> "Temporary"; };
            facts.add(a.contractMonths() != null ? t + ", " + a.contractMonths() + " months" : t);
        }
        if (!facts.isEmpty()) sb.append(String.join(" · ", facts)).append('\n');
        section(sb, "The role", a.description());
        section(sb, "What you need", join(a.requirements(), isBlank(a.mustHaveSkills()) ? null : "Must have: " + a.mustHaveSkills().trim(),
                a.minExperienceYears() == null ? null : "At least " + a.minExperienceYears() + " years' experience",
                isBlank(a.minQualification()) ? null : "Qualification: " + a.minQualification().trim()));
        section(sb, "Helpful to have", a.niceToHaveSkills());
        section(sb, "Hours", a.workHours());
        section(sb, "Benefits", a.benefits());
        if (a.closingDate() != null) sb.append("\nApplications close ").append(a.closingDate()).append('\n');
        if (!isBlank(a.eeStatement())) sb.append('\n').append(a.eeStatement().trim()).append('\n');
        sb.append("\nAdvertised by ").append(isBlank(agencyName) ? "the agency" : agencyName.trim());
        if (!isBlank(peaRegistrationNumber)) sb.append(", a registered private employment agency (no. ").append(peaRegistrationNumber.trim()).append(')');
        sb.append(". We never charge candidates a fee.");
        return sb.toString();
    }

    private static void section(StringBuilder sb, String heading, String body) {
        if (isBlank(body)) return;
        sb.append('\n').append(heading).append('\n').append(body.trim()).append('\n');
    }

    private static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (isBlank(p)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(p.trim());
        }
        return sb.toString();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
