package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A checklist of facts for a UIF parental, maternity or paternity claim (HR audit 2.6 leftover): what the system holds about the person's
 * leave and their pay. It is a fact sheet to help the person completing the claim; it is not the Department's form and claims no layout,
 * no month count and no entitlement. Holds the ID number, so it only ever goes into the file.
 */
public final class ParentalClaimFactsRules {

    private ParentalClaimFactsRules() {}

    public static final int DEFAULT_MONTHS = 12, MAX_MONTHS = 24;
    /** Leave types that can sit behind a claim. Which one applies is for the person completing it. */
    public static final List<String> LEAVE_TYPES = List.of(LeaveRules.MATERNITY, LeaveRules.PATERNITY, LeaveRules.PARENTAL);

    public record Leave(String type, LocalDate start, LocalDate end, BigDecimal days, String status) {}
    public record Pay(LocalDate periodStart, LocalDate periodEnd, LocalDate payDate, BigDecimal earnings, BigDecimal uifEmployee, BigDecimal uifEmployer) {}
    public record Facts(String employeeNumber, String surname, String firstNames, String idNumber, String passportNumber, LocalDate startDate,
                        String uifReference, int months, LocalDate payFrom, LocalDate payTo, List<Leave> leave, List<Pay> pay) {}

    public static String monthsProblem(int months) {
        return months < 1 || months > MAX_MONTHS ? "Choose between 1 and " + MAX_MONTHS + " months of payslips." : null;
    }

    /** The first day of the window: the first day of the month that is {@code months - 1} months before the month of {@code today}. */
    public static LocalDate payFrom(LocalDate today, int months) { return today.withDayOfMonth(1).minusMonths(months - 1L); }

    /** The checklist of what is missing, so the person knows before they start. */
    public static List<String> gaps(Facts f) {
        List<String> g = new java.util.ArrayList<>();
        if ((f.idNumber() == null || f.idNumber().isBlank()) && (f.passportNumber() == null || f.passportNumber().isBlank())) g.add("No ID or passport number is held for this person.");
        if (f.uifReference() == null || f.uifReference().isBlank()) g.add("The company's UIF reference is not set (UIF declaration settings).");
        if (f.leave().isEmpty()) g.add("No maternity, paternity or parental leave request is recorded for this person.");
        else if (f.leave().stream().noneMatch(l -> "APPROVED".equals(l.status()))) g.add("None of the leave requests is approved.");
        if (f.pay().isEmpty()) g.add("No payslips from finalised pay runs fall in the window.");
        return g;
    }

    public static String filename(String employeeNumber) {
        String safe = employeeNumber == null ? "" : employeeNumber.replaceAll("[^A-Za-z0-9]", "");
        return "UIF-claim-facts" + (safe.isEmpty() ? "" : "-" + safe) + ".csv";
    }

    /** Byte order mark first for Excel; text that starts like a formula is neutralised. Holds ID numbers. */
    public static String csv(Facts f) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("UIF claim facts (a checklist of what the system holds; it is not the Department's form)\r\n");
        row(sb, "Employee number", f.employeeNumber()); row(sb, "Surname", f.surname()); row(sb, "First names", f.firstNames());
        row(sb, "ID number", f.idNumber()); row(sb, "Passport number", f.passportNumber());
        row(sb, "Employment start date", f.startDate() == null ? "" : f.startDate().toString());
        row(sb, "Employer UIF reference", f.uifReference());
        sb.append("\r\nStill to find\r\n");
        List<String> gaps = gaps(f);
        if (gaps.isEmpty()) sb.append("Nothing missing from what the system holds\r\n"); else for (String g : gaps) sb.append(PayrollPaymentRules.cell(g)).append("\r\n");
        sb.append("\r\nLeave requests\r\nLeave type,From,To,Days,Status\r\n");
        for (Leave l : f.leave()) sb.append(PayrollPaymentRules.cell(l.type())).append(',').append(l.start()).append(',').append(l.end()).append(',')
                .append(l.days().toPlainString()).append(',').append(PayrollPaymentRules.cell(l.status())).append("\r\n");
        sb.append("\r\nPayslips from finalised pay runs paid ").append(f.payFrom()).append(" to ").append(f.payTo()).append(" (").append(f.months()).append(" months)\r\n");
        sb.append("Period from,Period to,Pay date,Total earnings,UIF taken from the employee,UIF from the employer\r\n");
        for (Pay p : f.pay()) sb.append(p.periodStart()).append(',').append(p.periodEnd()).append(',').append(p.payDate()).append(',')
                .append(p.earnings().toPlainString()).append(',').append(p.uifEmployee().toPlainString()).append(',').append(p.uifEmployer().toPlainString()).append("\r\n");
        sb.append("\r\nNotes\r\nComplete and file the claim yourself with the Department of Employment and Labour. No form layout, month count or entitlement is claimed here.\r\n");
        sb.append("The window of payslips is your choice and is not the form's rule: use the months the claim asks for.\r\n");
        return sb.toString();
    }

    private static void row(StringBuilder sb, String label, String value) { sb.append(label).append(',').append(PayrollPaymentRules.cell(value)).append("\r\n"); }
}
