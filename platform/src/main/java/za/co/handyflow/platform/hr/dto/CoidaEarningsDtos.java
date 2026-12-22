package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class CoidaEarningsDtos {
    private CoidaEarningsDtos() {}

    /** One person, with no identity numbers (those are only in the downloaded file). */
    public record Line(String employeeNumber, String name, BigDecimal earnings, BigDecimal counted, boolean overMaximum, String check) {}

    public record Worksheet(int endYear, LocalDate from, LocalDate to, BigDecimal maximum, int people, int overMaximum, BigDecimal totalPaid, BigDecimal totalCounted,
                            BigDecimal averageEmployees, List<Line> lines, List<String> notes) {}
}
