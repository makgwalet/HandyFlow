package za.co.handyflow.platform.hr.domain.model;

/**
 * Notes from payroll staff to an employee about one payslip. The words are the staff member's own (the internal pay run points are never copied across),
 * short, and never hold an identity number. A note can be added to a pay run that has not been cancelled; an employee sees it only once the run is issued. Pure.
 */
public final class PayslipNoteRules {

    public static final int MAX = 300;

    private PayslipNoteRules() {}

    public static String problem(String note) {
        if (note == null || note.trim().length() < 5) return "Write the note for the employee (at least a few words).";
        if (note.trim().length() > MAX) return "The note is too long (at most " + MAX + " characters).";
        if (looksLikeIdNumber(note)) return "Do not put an identity number in a note.";
        return null;
    }

    public static String runProblem(String runStatus) {
        return PayRunWorkflowRules.CANCELLED.equals(runStatus) ? "This pay run was cancelled, so a note cannot be added." : null;
    }

    /** Whether an employee may see notes of this run: only once it is issued. */
    public static boolean visibleToEmployee(String runStatus) { return PayRunWorkflowRules.isIssued(runStatus); }

    /** 13 digits in a row, ignoring spaces and dashes, which is how an identity number looks. */
    public static boolean looksLikeIdNumber(String text) {
        if (text == null) return false;
        int run = 0;
        for (char c : text.toCharArray()) {
            if (c >= '0' && c <= '9') { run++; if (run >= 13) return true; }
            else if (c != ' ' && c != '-') run = 0;
        }
        return false;
    }
}
