package za.co.handyflow.platform.payrollbureau.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class PayImportDtos {
    private PayImportDtos() {}

    /** VALID | DUPLICATE | ERROR | IMPORTED (after a commit). */
    public record Row(int rowNumber, String status, List<String> problems, List<String> warnings,
                      String firstName, String lastName, String idNumber, LocalDate startDate, BigDecimal grossSalary, String payGroup,
                      String employeeNumber) {}

    public record Preview(String fileName, boolean committed, List<String> missingColumns, List<String> ignoredColumns,
                          int total, int valid, int duplicates, int errors, int imported, List<Row> rows) {}
}
