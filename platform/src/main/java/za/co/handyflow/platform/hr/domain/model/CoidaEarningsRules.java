package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * A worksheet for the Compensation Fund's annual Return of Earnings: what each person was paid between 1 March and the last day of February, each person's
 * earnings held to the Fund's yearly maximum, and the average number of people paid. The maximum is the Fund's figure for the year and is typed in by the person
 * making the worksheet from the Fund's notice; no figure is held here. The worksheet counts everyone paid. Directors of a company and members of a close
 * corporation are left out of the return and are not marked in HR, so they are to be taken out by hand. It is not the Fund's form and says nothing about what a
 * company owes. Pure.
 */
public final class CoidaEarningsRules {

    private CoidaEarningsRules() {}

    public static final BigDecimal MAX_CAP = new BigDecimal("100000000");

    public static LocalDate periodStart(int endYear) { return LocalDate.of(endYear - 1, 3, 1); }
    public static LocalDate periodEnd(int endYear) { return YearMonth.of(endYear, 2).atEndOfMonth(); }

    public static String yearProblem(int endYear) { return endYear < 2000 || endYear > 2100 ? "Give the year the period ends in (the February), for example 2027." : null; }

    public static String capProblem(BigDecimal cap) {
        if (cap == null || cap.signum() <= 0) return "Enter the maximum earnings per person for the year, from the Compensation Fund's notice.";
        return cap.compareTo(MAX_CAP) > 0 ? "That maximum is not credible. Check the Fund's notice." : null;
    }

    /** The twelve months of the period in order, March first. */
    public static List<YearMonth> months(int endYear) {
        List<YearMonth> out = new ArrayList<>();
        for (int i = 0; i < 12; i++) out.add(YearMonth.of(endYear - 1, 3).plusMonths(i));
        return out;
    }

    public record Person(String employeeNumber, String lastName, String firstName, String idNumber, String passportNumber, BigDecimal earnings) {}

    public record Row(String employeeNumber, String lastName, String firstName, String idNumber, String passportNumber,
                      BigDecimal earnings, BigDecimal counted, boolean overMaximum, String check) {}

    public record Result(List<Row> rows, BigDecimal totalPaid, BigDecimal totalCounted, int people, int overMaximum, BigDecimal averageEmployees) {}

    static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal money(BigDecimal v) { return nz(v).setScale(2, RoundingMode.HALF_UP); }

    public static final String NO_IDENTITY = "No ID number or passport on record";

    /**
     * @param monthlyHeadcount how many people were paid in each month of the period (any length; the average is over twelve months, a month with no pay counting as none)
     */
    public static Result build(List<Person> people, BigDecimal cap, List<Integer> monthlyHeadcount) {
        String bad = capProblem(cap);
        if (bad != null) throw new IllegalArgumentException(bad);
        List<Row> rows = new ArrayList<>();
        BigDecimal paid = BigDecimal.ZERO, counted = BigDecimal.ZERO;
        int over = 0;
        for (Person p : people) {
            BigDecimal e = money(p.earnings());
            BigDecimal c = e.signum() < 0 ? BigDecimal.ZERO.setScale(2) : e.min(cap.setScale(2, RoundingMode.HALF_UP));
            boolean overMax = e.compareTo(cap) > 0;
            boolean noId = blank(p.idNumber()) && blank(p.passportNumber());
            rows.add(new Row(p.employeeNumber(), p.lastName(), p.firstName(), p.idNumber(), p.passportNumber(), e, c, overMax, noId ? NO_IDENTITY : null));
            paid = paid.add(e); counted = counted.add(c);
            if (overMax) over++;
        }
        int sum = 0;
        for (Integer n : monthlyHeadcount) sum += n == null ? 0 : n;
        BigDecimal avg = BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(12), 1, RoundingMode.HALF_UP);
        return new Result(rows, money(paid), money(counted), rows.size(), over, avg);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Byte order mark first for Excel; text that starts like a formula is neutralised. Holds ID numbers. */
    public static String csv(Result r, int endYear) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("Employee number,Surname,First names,ID number,Passport number,Earnings paid ").append(periodStart(endYear)).append(" to ").append(periodEnd(endYear))
          .append(",Earnings counted (held to the maximum),Over the maximum,Check\r\n");
        for (Row w : r.rows()) {
            sb.append(PayrollPaymentRules.cell(w.employeeNumber())).append(',').append(PayrollPaymentRules.cell(w.lastName())).append(',')
              .append(PayrollPaymentRules.cell(w.firstName())).append(',').append(PayrollPaymentRules.cell(w.idNumber())).append(',')
              .append(PayrollPaymentRules.cell(w.passportNumber())).append(',').append(w.earnings().toPlainString()).append(',')
              .append(w.counted().toPlainString()).append(',').append(w.overMaximum() ? "Yes" : "No").append(',').append(PayrollPaymentRules.cell(w.check())).append("\r\n");
        }
        sb.append("Total,,,,,").append(r.totalPaid().toPlainString()).append(',').append(r.totalCounted().toPlainString()).append(',').append(r.overMaximum()).append(",\r\n");
        sb.append("Average number of people paid in the twelve months,").append(r.averageEmployees().toPlainString()).append(",,,,,,,\r\n");
        return sb.toString();
    }

    public static String filename(int endYear) { return "COIDA-earnings-" + (endYear - 1) + "-03-to-" + endYear + "-02.csv"; }
}
