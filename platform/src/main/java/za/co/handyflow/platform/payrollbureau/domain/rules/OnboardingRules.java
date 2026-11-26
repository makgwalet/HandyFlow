package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.util.ArrayList;
import java.util.List;

/** The fixed onboarding checklist for a new client. Steps are worked out from the client's data, never ticked by hand. */
public final class OnboardingRules {
    private OnboardingRules() {}

    public record Facts(boolean hasTradingName, boolean hasPayeReference, boolean hasUifReference, boolean hasSdlReference,
                        boolean hasPayFrequency, boolean hasPayDay, int activeEmployees, int employeesMissingDetails,
                        boolean hasConsultant, boolean hasReviewer, boolean hasSla) {}

    public record Step(String key, String label, boolean required, boolean done, String hint) {}

    public static List<Step> checklist(Facts f) {
        List<Step> s = new ArrayList<>();
        s.add(new Step("COMPANY", "Company details captured", true, f.hasTradingName(), "Trading name and contact person."));
        s.add(new Step("PAYE", "PAYE reference", true, f.hasPayeReference(), "Needed for the EMP201 and tax certificates."));
        s.add(new Step("UIF", "UIF reference", true, f.hasUifReference(), "Needed for the UIF declaration."));
        s.add(new Step("SDL", "SDL reference", false, f.hasSdlReference(), "Leave empty if the client is exempt from SDL."));
        s.add(new Step("SCHEDULE", "Pay frequency and pay day", true, f.hasPayFrequency() && f.hasPayDay(), "Sets when each run is due."));
        s.add(new Step("EMPLOYEES", "At least one employee loaded", true, f.activeEmployees() > 0, "Add them one by one or import a list."));
        s.add(new Step("EMPLOYEE_DETAILS", "Employees have tax number and bank details", true,
                f.activeEmployees() > 0 && f.employeesMissingDetails() == 0,
                f.employeesMissingDetails() > 0 ? f.employeesMissingDetails() + " employee(s) are missing a tax number or bank details." : "Load employees first."));
        s.add(new Step("CONSULTANT", "Consultant assigned", true, f.hasConsultant(), "The person who runs this client's payroll."));
        s.add(new Step("REVIEWER", "Reviewer assigned", true, f.hasReviewer(), "A different person who checks each run."));
        s.add(new Step("SLA", "Service level agreed", false, f.hasSla(), "Cut-off days before pay date."));
        return s;
    }

    /** Required steps still open, in checklist order. */
    public static List<Step> missingRequired(List<Step> steps) {
        return steps.stream().filter(x -> x.required() && !x.done()).toList();
    }

    public static boolean complete(List<Step> steps) { return missingRequired(steps).isEmpty(); }

    /** Plain-English tally, for example "7 of 8 required steps done". */
    public static String summary(List<Step> steps) {
        long required = steps.stream().filter(Step::required).count();
        long done = steps.stream().filter(x -> x.required() && x.done()).count();
        return done + " of " + required + " required steps done";
    }
}
