package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CostingDtos {

    private CostingDtos() {}

    public record CostCentre(UUID id, String code, String name, boolean active) {}
    public record PayGroup(UUID id, String name, boolean active) {}
    public record Person(UUID employeeId, String employeeName, UUID costCentreId, String costCentre, UUID payGroupId, String payGroup, Instant setAt) {}
    public record View(List<CostCentre> costCentres, List<PayGroup> payGroups, List<Person> people, String note) {}

    public record AddCostCentre(String code, String name) {}
    public record AddPayGroup(String name) {}
    public record SetActive(boolean active) {}
    /** A blank costCentreId or payGroupId clears it for that person. */
    public record Assign(UUID costCentreId, UUID payGroupId, String reason) {}

    public record ReportLine(UUID costCentreId, String costCentre, int employees, BigDecimal earnings, BigDecimal paye, BigDecimal uif, BigDecimal sdl, BigDecimal netPay) {}
    public record Report(UUID payRunId, String payRunNumber, List<ReportLine> lines) {}
}
