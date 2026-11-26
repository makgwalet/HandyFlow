package za.co.handyflow.platform.payrollbureau.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayBureauDashboardDtos {
    private PayBureauDashboardDtos() {}

    public record Dashboard(
            LocalDate today,
            int activeClients, int newClientsThisMonth, int employees,
            BigDecimal payrollThisMonth, BigDecimal payrollLastMonth, BigDecimal payrollChangePercent,
            int runsCompleted, int runsInProgress, int clientsWithoutRun,
            BigDecimal complianceRate, int deadlinesChecked,
            Attention attention,
            List<DeadlineRow> upcomingDeadlines,
            List<MonthRow> months,
            List<ClientRow> clients) {}

    public record Attention(int runsAwaitingClient, int runsOpenPastPayDate, int unbilledRuns,
                            int overdueFeeNotes, BigDecimal overdueFeeNotesAmount, int overdueDeadlines) {}

    public record DeadlineRow(UUID id, UUID clientId, String clientName, String type, int periodYear, Integer periodMonth,
                              LocalDate dueDate, String status, long daysLeft) {}

    public record MonthRow(String month, BigDecimal revenue, BigDecimal cost, BigDecimal profit) {}

    public record ClientRow(UUID clientId, String clientName, String payFrequency, int employees, LocalDate lastPayDate,
                            String lastRunStatus, BigDecimal revenueLast12Months, String health) {}

    /** One run in the bureau-wide list. */
    public record RunRow(UUID id, UUID clientId, String clientName, String runNumber, LocalDate periodStart, LocalDate periodEnd,
                         LocalDate payDate, String status, int employees, BigDecimal gross, BigDecimal net, boolean billed) {}

    /** One fee note in the bureau-wide list. */
    public record FeeNoteRow(UUID id, UUID clientId, String clientName, String invoiceNumber, LocalDate invoiceDate, LocalDate dueDate,
                             BigDecimal total, BigDecimal balance, String status, boolean overdue) {}
}
