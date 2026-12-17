package za.co.handyflow.platform.pos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** T3: lines to price. Nothing is saved, no stock is checked or moved. */
public record PriceCartRequest(
        @NotEmpty @Size(max = 200) @Valid List<ProcessSaleRequest.SaleLineItem> items,
        BigDecimal transactionDiscountPct
) {}
