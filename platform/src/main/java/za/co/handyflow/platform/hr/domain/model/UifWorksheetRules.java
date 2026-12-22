package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * The monthly UIF worksheet: one line a person for the pay runs behind one EMP201, to key into the UIF declaration (uFiling) or hand to whoever does.
 * It is a worksheet built from finalised payslips, not the file the Department's system takes: nothing here says what that system needs, so check the
 * columns against it. A line that needs a look says why in the last column; the worksheet does not decide whether UIF was owed.
 */
public final class UifWorksheetRules {

    private UifWorksheetRules() {}

    public static final String NO_IDENTITY = "No ID number or passport on record";
    public static final String NO_UIF = "Paid but no UIF taken: check whether this person is exempt";

    /** One person's totals over the runs of the month. */
    public record Line(String employeeNumber, String lastName, String firstName, String idNumber, String passportNumber,
                       LocalDate startDate, LocalDate endDate, BigDecimal earnings, BigDecimal uifEmployee, BigDecimal uifEmployer) {
        public BigDecimal uifTotal() { return nz(uifEmployee).add(nz(uifEmployer)); }
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal money(BigDecimal v) { return nz(v).setScale(2, RoundingMode.HALF_UP); }

    /** @return what needs a look on this line, or null. */
    public static String note(Line l) {
        boolean noId = blank(l.idNumber()) && blank(l.passportNumber());
        boolean noUif = nz(l.earnings()).signum() > 0 && l.uifTotal().signum() == 0;
        if (noId && noUif) return NO_IDENTITY + "; " + NO_UIF;
        if (noId) return NO_IDENTITY;
        if (noUif) return NO_UIF;
        return null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Byte order mark first so Excel reads it as UTF-8; text starting with a formula character is neutralised. A total line closes the file. */
    public static String csv(List<Line> lines) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("Employee number,Surname,First names,ID number,Passport number,Start date,End date,Earnings,UIF employee,UIF employer,UIF total,Check\r\n");
        BigDecimal earn = BigDecimal.ZERO, emp = BigDecimal.ZERO, er = BigDecimal.ZERO;
        for (Line l : lines) {
            sb.append(PayrollPaymentRules.cell(l.employeeNumber())).append(',').append(PayrollPaymentRules.cell(l.lastName())).append(',')
              .append(PayrollPaymentRules.cell(l.firstName())).append(',').append(PayrollPaymentRules.cell(l.idNumber())).append(',')
              .append(PayrollPaymentRules.cell(l.passportNumber())).append(',').append(l.startDate() == null ? "" : l.startDate()).append(',')
              .append(l.endDate() == null ? "" : l.endDate()).append(',').append(money(l.earnings()).toPlainString()).append(',')
              .append(money(l.uifEmployee()).toPlainString()).append(',').append(money(l.uifEmployer()).toPlainString()).append(',')
              .append(money(l.uifTotal()).toPlainString()).append(',').append(PayrollPaymentRules.cell(note(l))).append("\r\n");
            earn = earn.add(nz(l.earnings())); emp = emp.add(nz(l.uifEmployee())); er = er.add(nz(l.uifEmployer()));
        }
        sb.append("Total,,,,,,,").append(money(earn).toPlainString()).append(',').append(money(emp).toPlainString()).append(',')
          .append(money(er).toPlainString()).append(',').append(money(emp.add(er)).toPlainString()).append(",\r\n");
        return sb.toString();
    }

    public static String filename(LocalDate periodEnd) {
        return "UIF-worksheet-" + (periodEnd == null ? "month" : periodEnd.toString().substring(0, 7)) + ".csv";
    }

    /** True when the worksheet's UIF adds up to what the EMP201 says (to the cent). */
    public static boolean agreesWith(List<Line> lines, BigDecimal emp201Uif) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Line l : lines) sum = sum.add(l.uifTotal());
        return money(sum).compareTo(money(emp201Uif)) == 0;
    }
}
