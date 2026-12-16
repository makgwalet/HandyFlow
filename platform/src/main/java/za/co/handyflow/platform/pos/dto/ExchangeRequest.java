package za.co.handyflow.platform.pos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.math.BigDecimal;
import java.util.List;

/**
 * Phase 2D exchange: items come back from one earlier sale and new items go out, in one step.
 * {@code differenceMethod} (CASH, CARD or EFT) is how the customer pays when the new items cost more;
 * leave it empty when the two come to the same amount.
 */
public record ExchangeRequest(
        @NotEmpty List<ProcessRefundRequest.RefundLine> returnItems,
        @NotBlank String reason,
        String reasonCode,
        @NotEmpty List<ProcessSaleRequest.SaleLineItem> newItems,
        String differenceMethod,
        BigDecimal amountTendered,   // CASH only
        String paymentRef,           // card or EFT reference
        String notes
) {}
