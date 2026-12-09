package za.co.handyflow.platform.collectionsagency.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.time.LocalDate;
import java.util.List;

public record CreatePlacementBatchRequest(
        String batchReference, LocalDate placedDate, @NotEmpty @Valid List<DebtorPlacementLineRequest> lines,
        String notes,
        /** Optional: what the client's cover note says. When any of these three is given, the batch is checked before it is placed. */
        Integer statedCount, java.math.BigDecimal statedTotal, Boolean verify
) {}
