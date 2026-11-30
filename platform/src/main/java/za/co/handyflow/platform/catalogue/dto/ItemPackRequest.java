package za.co.handyflow.platform.catalogue.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** {@code price} is the pack's own selling price; blank means "unit price times quantity". */
public record ItemPackRequest(@NotBlank @Size(max = 40) String name, @NotNull BigDecimal quantity, @DecimalMin("0.00") BigDecimal price) {}
