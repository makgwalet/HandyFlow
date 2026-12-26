package za.co.handyflow.platform.agriculture.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The bodies and answers of the season budget routes. Limits that matter are enforced again in AgBudgetRules. */
public final class BudgetDtos {

    private BudgetDtos() {}

    /** A season budget gives {@code seasonId}; a period (livestock) budget gives {@code periodStart} and {@code periodEnd} instead. */
    public record Create(UUID seasonId, LocalDate periodStart, LocalDate periodEnd, @NotBlank @Size(max = 200) String name, @Size(max = 1000) String notes) {}

    /** {@code enterpriseId} null means "no enterprise" (crop cycles that belong to none). */
    public record LineIn(UUID enterpriseId, @NotBlank String category, @NotNull BigDecimal amount) {}

    /** Writes the whole set of lines of a draft: the lines sent replace the lines held. */
    public record SaveLines(@NotBlank @Size(max = 200) String name, @Size(max = 1000) String notes,
                            @NotNull @Size(max = 400) List<@Valid LineIn> lines) {}

    public record Summary(UUID id, UUID farmId, String kind, UUID seasonId, String seasonName, LocalDate periodStart, LocalDate periodEnd, String name, int revision, String status,
                          UUID preparedBy, String preparedByName, String approvedByName, Instant approvedAt, Instant updatedAt) {}

    public record LineOut(UUID enterpriseId, String category, BigDecimal amount) {}

    public record CategoryResult(String category, BigDecimal budget, BigDecimal actual, BigDecimal difference, BigDecimal percent, String state) {}

    public record EnterpriseResult(UUID enterpriseId, String enterpriseName, List<CategoryResult> categories,
                                   BigDecimal budgetCost, BigDecimal actualCost, BigDecimal budgetMargin, BigDecimal actualMargin) {}

    public record Detail(Summary summary, String notes, List<LineOut> lines, List<EnterpriseResult> enterprises, EnterpriseResult total, List<String> notesAboutActuals) {}
}
