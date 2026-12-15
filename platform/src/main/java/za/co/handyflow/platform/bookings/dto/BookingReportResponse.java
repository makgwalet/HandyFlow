package za.co.handyflow.platform.bookings.dto;

import za.co.handyflow.platform.bookings.domain.model.ReportRules.Count;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The Bookings report for a range of days (by the day of the appointment). Rates are percentages; null means there is nothing to base one on. */
public record BookingReportResponse(LocalDate from, LocalDate to, Totals totals, List<Row> byService, List<Row> byPerson, List<SourceRow> bySource,
                                    List<Count> byWeekday, List<Count> byHour, Integer busiestWeekday, Integer busiestHour) {

    public record Totals(int total, int pending, int confirmed, int inProgress, int completed, int cancelled, int noShow, Double noShowPercent,
                         Double cancelledPercent, BigDecimal revenue, BigDecimal lostToNoShows, BigDecimal averageSale) {}

    /** One service or one person. Booked = not cancelled. Hours are completed + booked time; revenue per hour is over completed time. */
    public record Row(String name, int booked, int completed, int noShow, Double noShowPercent, BigDecimal revenue, double bookedHours, BigDecimal revenuePerHour) {}

    public record SourceRow(String source, int total, int cancelled) {}
}
