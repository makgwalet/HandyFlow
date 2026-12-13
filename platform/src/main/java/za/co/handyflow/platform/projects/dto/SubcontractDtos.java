package za.co.handyflow.platform.projects.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.projects.domain.model.SubcontractOrder;
import za.co.handyflow.platform.projects.domain.model.SubcontractOrderLine;
import za.co.handyflow.platform.projects.domain.model.SubcontractPackage;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for subcontract packages and orders. */
public final class SubcontractDtos {
    private SubcontractDtos() {}

    public record PackageRequest(@NotBlank @Size(max = 200) String name, @Size(max = 4000) String scope, UUID budgetLineId, BigDecimal budgetAmount) {}

    public record PackageResponse(UUID id, int packageNumber, String name, String scope, UUID budgetLineId, BigDecimal budgetAmount,
                                  String status, BigDecimal orderedAmount) {
        public static PackageResponse of(SubcontractPackage p, BigDecimal orderedAmount) {
            return new PackageResponse(p.getId(), p.getPackageNumber(), p.getName(), p.getScope(), p.getBudgetLineId(),
                    p.getBudgetAmount(), p.getStatus(), orderedAmount);
        }
    }

    public record OrderLineRequest(@NotBlank @Size(max = 300) String description, @NotNull BigDecimal amount) {}

    public record OrderRequest(@NotNull UUID packageId, @NotNull UUID supplierId, BigDecimal retentionPct, LocalDate startDate, LocalDate endDate,
                               @NotNull @Valid List<OrderLineRequest> lines) {}

    public record IssueRequest(@Size(max = 1000) String overrideReason) {}

    public record OrderResponse(UUID id, UUID packageId, String packageName, int orderNumber, String label, UUID supplierId, String supplierName,
                                UUID budgetLineId, BigDecimal amount, BigDecimal retentionPct, LocalDate startDate, LocalDate endDate,
                                String status, BigDecimal committed, String complianceOverrideReason, String overrideByName,
                                Instant issuedAt, Instant createdAt) {
        public static OrderResponse of(SubcontractOrder o, String packageName) {
            return new OrderResponse(o.getId(), o.getPackageId(), packageName, o.getOrderNumber(), label(o.getOrderNumber()),
                    o.getSupplierId(), o.getSupplierName(), o.getBudgetLineId(), o.getAmount(), o.getRetentionPct(),
                    o.getStartDate(), o.getEndDate(), o.getStatus(), o.getCommitted(), o.getComplianceOverrideReason(),
                    o.getOverrideByName(), o.getIssuedAt(), o.getCreatedAt());
        }
        public static String label(int n) { return String.format("SC-%03d", n); }
    }

    public record LineResponse(UUID id, int lineNumber, String description, BigDecimal amount) {
        public static LineResponse of(SubcontractOrderLine l) { return new LineResponse(l.getId(), l.getLineNumber(), l.getDescription(), l.getAmount()); }
    }

    public record ComplianceView(String overall, List<String> problems, boolean blocked) {}

    public record OrderDetail(OrderResponse order, List<LineResponse> lines, ComplianceView compliance) {}

    public record SupplierView(UUID id, String name) {}
}
