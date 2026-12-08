package za.co.handyflow.platform.accountant.application.internal;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pure SARS due-date rules (no database). Every due date that lands on a weekend or
 * public holiday moves to the last business day BEFORE it.
 *
 * period_year = the tax year (for provisional tax and ITR14: the year the financial
 * year ENDS) or the year the period ends (VAT, EMP201).
 *
 * VAT201: eFiling = last business day of the month after the period ends (SARS).
 * EMP201: 7th of the month after the payroll month.
 * EMP501: interim (Mar-Aug) 31 Oct; annual (Mar-Feb) 31 May.
 * IRP6:   P1 = 6 months after the year starts; P2 = last day of the year; P3 (voluntary) =
 *         30 Sep for a February year-end, otherwise 6 months after year-end.
 * ITR14:  12 months after the financial year-end (companies and CCs).
 * ITR12 / ITR12T: individuals and sole proprietors / trusts, on the closing date SARS gazettes for that tax year
 *         (passed in as {@code seasons}; no date for a year means no deadline is made). Gazetted dates are not moved.
 */
public final class DeadlineRules {

    public record Due(String type, int periodYear, Integer periodMonth, LocalDate raw, LocalDate adjusted) {}

    /** What this client has to file. */
    public record Profile(String entityType, String vatCategory, int yearEndMonth,
                          boolean payeRegistered, boolean provisionalTaxpayer) {}

    private static final Set<String> COMPANY = Set.of("PTY_LTD", "CC");
    private static final Set<String> PERSON = Set.of("INDIVIDUAL", "SOLE_PROP");

    public static final String ITR12_NONPROV = "ITR12_NONPROV", ITR12_PROV = "ITR12_PROV", ITR12T = "ITR12T";

    private DeadlineRules() {}

    public static List<Due> forClient(Profile p, int year, Predicate<LocalDate> isHoliday) {
        return forClient(p, year, isHoliday, java.util.Map.of());
    }

    /** {@code seasons}: gazetted closing dates for this tax year, keyed ITR12_NONPROV, ITR12_PROV, ITR12T. */
    public static List<Due> forClient(Profile p, int year, Predicate<LocalDate> isHoliday, java.util.Map<String, LocalDate> seasons) {
        return forClient(p, year, isHoliday, seasons, DeadlineSettings.DEFAULT);
    }

    /** {@code settings}: the practice's approved DEADLINES rule set, or {@link DeadlineSettings#DEFAULT}. */
    public static List<Due> forClient(Profile p, int year, Predicate<LocalDate> isHoliday, java.util.Map<String, LocalDate> seasons,
                                      DeadlineSettings settings) {
        DeadlineSettings cfg = settings == null ? DeadlineSettings.DEFAULT : settings;
        // Closing dates approved in the practice's DEADLINES rule set win over the seeded table for the same tax year.
        java.util.Map<String, LocalDate> merged = new java.util.HashMap<>(seasons);
        cfg.filingSeasons().forEach((k, v) -> { if (k.endsWith(":" + year)) merged.put(k.substring(0, k.indexOf(':')), v); });
        seasons = merged;
        List<Due> out = new ArrayList<>();

        if (p.payeRegistered()) {
            // Payroll month M is due on the 7th of M+1. December's falls in January of the next year.
            for (int month = 1; month <= 12; month++) {
                LocalDate raw = month == 12 ? LocalDate.of(year + 1, 1, cfg.emp201Day()) : LocalDate.of(year, month + 1, cfg.emp201Day());
                out.add(due("EMP201", year, month, raw, isHoliday));
            }
            out.add(due("EMP501", year, 8, cfg.emp501Interim().atYear(year), isHoliday)); // interim, Mar-Aug
            out.add(due("EMP501", year, null, cfg.emp501Annual().atYear(year), isHoliday)); // annual, Mar-Feb
        }

        if (p.vatCategory() != null && !p.vatCategory().isBlank()) {
            for (int periodEnd : vatPeriodEnds(p.vatCategory().trim().toUpperCase(), p.yearEndMonth())) {
                YearMonth after = YearMonth.of(year, periodEnd).plusMonths(1);
                LocalDate vatRaw = DeadlineSettings.DAY_25.equals(cfg.vatDue()) ? after.atDay(25) : after.atEndOfMonth();
                out.add(due("VAT201", year, periodEnd, vatRaw, isHoliday));
            }
        }

        LocalDate yearEnd = YearMonth.of(year, p.yearEndMonth()).atEndOfMonth();

        if (COMPANY.contains(p.entityType())) {
            out.add(due("ITR14", year, null, endOfMonth(yearEnd.plusMonths(12)), isHoliday));
        }

        if (PERSON.contains(p.entityType())) {
            LocalDate d = seasons.get(p.provisionalTaxpayer() ? ITR12_PROV : ITR12_NONPROV);
            if (d != null) out.add(new Due("ITR12", year, null, d, d));
        }
        if ("TRUST".equals(p.entityType())) {
            LocalDate d = seasons.get(ITR12T);
            if (d != null) out.add(new Due("ITR12T", year, null, d, d));
        }

        if (p.provisionalTaxpayer()) {
            out.add(due("IRP6_P1", year, null, endOfMonth(yearEnd.minusMonths(6)), isHoliday));
            out.add(due("IRP6_P2", year, null, yearEnd, isHoliday));
            LocalDate p3 = p.yearEndMonth() == 2
                    ? LocalDate.of(year, 9, 30)
                    : endOfMonth(yearEnd.plusMonths(6));
            out.add(due("IRP6_P3", year, null, p3, isHoliday));
        }
        return out;
    }

    /** Months in which each VAT tax period ends, per VAT Act s27. */
    public static List<Integer> vatPeriodEnds(String category, int yearEndMonth) {
        return switch (category) {
            case "A" -> List.of(1, 3, 5, 7, 9, 11);
            case "B" -> List.of(2, 4, 6, 8, 10, 12);
            case "C" -> List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
            case "D" -> List.of(2, 8);
            case "E" -> List.of(yearEndMonth);
            case "F" -> List.of(2, 6, 10);
            default -> List.of();
        };
    }

    public static LocalDate adjust(LocalDate date, Predicate<LocalDate> isHoliday) {
        LocalDate d = date;
        while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY || isHoliday.test(d))
            d = d.minusDays(1);
        return d;
    }

    private static LocalDate endOfMonth(LocalDate d) { return YearMonth.from(d).atEndOfMonth(); }

    private static Due due(String type, int year, Integer month, LocalDate raw, Predicate<LocalDate> h) {
        return new Due(type, year, month, raw, adjust(raw, h));
    }
}
