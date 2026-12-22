package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The monthly UIF declaration file in the Department of Employment and Labour's "Simple Comma Delimited" layout of its published electronic declaration
 * specification (version E03, format U2): one creator record, an employee record for each person, then the employer record with the totals. Pure.
 * <p>
 * The layout here is read from that published specification, which is old. Nothing here says the Department's system still takes it unchanged, or
 * that a file passes its checks: it makes a file for a person to check and submit. A TEST file is made unless the person asks for LIVE. Fields the
 * specification calls required that the payroll cannot know (the reason for no contribution, how employment ended where it is not one of the
 * Department's reasons) are left blank and listed as problems, never guessed.
 */
public final class UifDeclarationRules {

    private UifDeclarationRules() {}

    public static final String RECORD_CREATOR = "UICR", RECORD_EMPLOYEE = "UIWK", RECORD_EMPLOYER = "UIEM", FORMAT = "U2", VERSION = "E03";

    /** Declaration details of the company. {@code uifReference} is digits only, without the slash. */
    public record Settings(String uifReference, String payeNumber, String contactPerson, String contactPhone, String contactEmail) {}

    /** One person's month, totalled over the pay runs of the month. */
    public record Line(String employeeNumber, String idNumber, String passportNumber, String lastName, String firstName, LocalDate dateOfBirth,
                       LocalDate startDate, LocalDate endDate, String status, String endType,
                       BigDecimal remuneration, BigDecimal subjectToUif, BigDecimal uifEmployee, BigDecimal uifEmployer, boolean baseAgrees) {
        public BigDecimal uifTotal() { return nz(uifEmployee).add(nz(uifEmployer)); }
    }

    public record Declaration(String content, List<String> problems, BigDecimal totalRemuneration, BigDecimal totalSubject, BigDecimal totalUif, int employees) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal money(BigDecimal v) { return nz(v).setScale(2, RoundingMode.HALF_UP); }

    // ---- settings ----

    /** The reference as the Department writes it, digits only and without the slash, or null when it is not usable. */
    public static String normaliseReference(String raw) {
        if (raw == null) return null;
        String d = raw.replaceAll("[\\s/]", "");
        return d.matches("\\d{1,9}") ? d : null;
    }

    public static String referenceProblem(String raw) {
        return normaliseReference(raw) == null ? "Enter the UIF reference number as the Department gave it, for example 1234567/8 (digits and the slash only)." : null;
    }

    public static String payeProblem(String paye) {
        if (paye == null || paye.isBlank()) return null;
        return paye.trim().matches("7\\d{9}") ? null : "A PAYE number is 10 digits starting with 7. Leave it blank if the company is not registered with SARS.";
    }

    public static String contactProblem(String person, String phone, String email) {
        if (person == null || person.isBlank()) return "Give the name of the contact person.";
        if (person.trim().length() > 30) return "The contact person's name is at most 30 characters.";
        if (phone == null || phone.isBlank()) return "Give the contact telephone number.";
        if (phone.trim().length() > 16) return "The telephone number is at most 16 characters.";
        if (email != null && !email.isBlank() && (email.trim().length() > 50 || !email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")))
            return "Enter a valid e-mail address of at most 50 characters, or leave it blank.";
        return null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }

    /** The reference as the file holds it: nine digits with leading zeros kept. */
    public static String reference9(String digits) { return String.format("%9s", digits).replace(' ', '0'); }

    /** {@code uuuuuuuu.nnn}: the last eight digits of the reference and a three digit file number. */
    public static String filename(String digits, int fileNumber) {
        String nine = reference9(digits);
        return nine.substring(1) + "." + String.format("%03d", fileNumber);
    }

    public static String fileNumberProblem(int n) { return n < 1 || n > 999 ? "The file number is from 1 to 999." : null; }

    // ---- employment status ----

    /**
     * The Department's employment status code for the month, or null when it cannot be told from what is recorded. Someone still employed after the
     * month ended is 01 (active). How employment ended maps only where the Department has the same reason; anything else is left for a person.
     */
    public static String statusCode(String status, String endType, LocalDate endDate, LocalDate monthEnd) {
        boolean left = "TERMINATED".equals(status) && endDate != null && !endDate.isAfter(monthEnd);
        if (!left) return "01";
        if (endType == null) return null;
        return switch (endType) {
            case NoticeRules.RESIGNATION -> "06";
            case NoticeRules.SUMMARY_DISMISSAL, NoticeRules.EMPLOYER_NOTICE -> "04";
            case NoticeRules.RETRENCHMENT -> "11";
            case NoticeRules.CONTRACT_END -> "05";
            default -> null;   // mutual agreement, other: no matching code, a person chooses
        };
    }

    // ---- the file ----

    private static final String CRLF = "\r\n";

    /** ASCII only, no double quotes or commas inside a text field: accents are dropped, anything else becomes a question mark. */
    public static String text(String v, int max) {
        if (v == null) return "";
        String s = Normalizer.normalize(v, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace("\"", "").replace(",", " ").replaceAll("[\\r\\n]+", " ").trim();
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) b.append(c >= 32 && c < 127 ? c : '?');
        String out = b.toString();
        return out.length() > max ? out.substring(0, max) : out;
    }

    private static String q(String v, int max) { return v == null || v.isBlank() ? "" : "\"" + text(v, max) + "\""; }
    private static String date(LocalDate d) { return d == null ? "" : String.format("%04d%02d%02d", d.getYear(), d.getMonthValue(), d.getDayOfMonth()); }
    private static String amount(BigDecimal v) { return money(v).toPlainString(); }

    private static String employeeRecord(Settings s, Line l, String idField, String otherField, String reason, String statusCode) {
        return String.join(",",
                q(RECORD_EMPLOYEE, 4), q(reference9(s.uifReference()), 9),
                idField, otherField, q(l.employeeNumber(), 25),
                q(l.lastName(), 120), q(l.firstName(), 90),
                date(l.dateOfBirth()), date(l.startDate()), date(l.endDate()),
                statusCode == null ? "" : statusCode, reason == null ? "" : reason,
                amount(l.remuneration()), amount(l.subjectToUif()), amount(l.uifTotal()),
                "", "", "") + CRLF;
    }

    /**
     * @param monthEnd the last day of the payroll month; its year and month are the payroll month of the file
     * @param live     LIVE when true, otherwise TEST (the Department checks a test file but does not store it)
     */
    public static Declaration build(Settings s, LocalDate monthEnd, boolean live, List<Line> lines) {
        List<String> problems = new ArrayList<>();
        StringBuilder out = new StringBuilder();
        out.append(String.join(",", q(RECORD_CREATOR, 4), q(FORMAT, 2), q(VERSION, 3), q(reference9(s.uifReference()), 9), q(live ? "LIVE" : "TEST", 4),
                q(s.contactPerson(), 30), q(s.contactPhone(), 16), q(s.contactEmail(), 50), String.format("%04d%02d", monthEnd.getYear(), monthEnd.getMonthValue()))).append(CRLF);

        BigDecimal rem = BigDecimal.ZERO, subj = BigDecimal.ZERO, uif = BigDecimal.ZERO;
        for (Line l : lines) {
            String who = (l.lastName() == null ? "" : l.lastName()) + " " + (l.firstName() == null ? "" : l.firstName()) + " (" + l.employeeNumber() + ")";
            String id = l.idNumber() == null ? "" : l.idNumber().replaceAll("\\s", "");
            boolean idOk = id.matches("\\d{13}");
            String idField = idOk ? id : "";
            String other = !idOk && !id.isBlank() ? q(id, 16) : (l.passportNumber() != null && !l.passportNumber().isBlank() ? q(l.passportNumber(), 16) : "");
            if (idField.isEmpty() && other.isEmpty()) problems.add(who + ": no 13-digit ID number or passport on record; the employee number is sent as the alternate number only.");
            if (blank(l.lastName()) || blank(l.firstName())) problems.add(who + ": the surname or first names are missing.");
            if (l.dateOfBirth() == null) problems.add(who + ": no date of birth on record.");
            if (l.startDate() == null) problems.add(who + ": no start date on record.");
            String status = statusCode(l.status(), l.endType(), l.endDate(), monthEnd);
            if (status == null) problems.add(who + ": how employment ended is not recorded or has no matching Department reason, so the employment status is blank. Choose it by hand.");
            BigDecimal total = l.uifTotal();
            String reason = null;
            if (total.signum() == 0) problems.add(who + ": no UIF this month. The Department needs a reason for no contribution (01 to 06); the payroll does not know it, so it is blank. Add it by hand.");
            if (nz(l.remuneration()).signum() == 0 && total.signum() == 0) { /* already listed above */ }
            else if (nz(l.remuneration()).signum() == 0) problems.add(who + ": remuneration is zero but UIF was taken.");
            if (!l.baseAgrees()) problems.add(who + ": the remuneration subject to UIF worked out from the payslips does not give the UIF on them. Check the payslips before submitting.");
            out.append(employeeRecord(s, l, idField, other, reason, status));
            rem = rem.add(nz(l.remuneration())); subj = subj.add(nz(l.subjectToUif())); uif = uif.add(total);
        }
        out.append(String.join(",", q(RECORD_EMPLOYER, 4), q(reference9(s.uifReference()), 9), s.payeNumber() == null ? "" : s.payeNumber(),
                amount(rem), amount(subj), amount(uif), String.valueOf(lines.size()), q(s.contactEmail(), 50))).append(CRLF);
        if (lines.isEmpty()) problems.add("There are no employees in this month's pay runs.");
        return new Declaration(out.toString(), problems, money(rem), money(subj), money(uif), lines.size());
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
