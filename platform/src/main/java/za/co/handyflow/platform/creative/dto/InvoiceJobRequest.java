package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;

/** How much of the job's accepted quote to invoice now. Empty means all of what is left; a number is a part, such as a 50% deposit. */
public record InvoiceJobRequest(
        @DecimalMin("0.01") @DecimalMax("100") BigDecimal percent
) {}
