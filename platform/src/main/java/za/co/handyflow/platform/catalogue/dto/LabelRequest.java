package za.co.handyflow.platform.catalogue.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Which items to print labels for, and on which A4 sheet. {@code startAt} is the first free label on a part-used sheet (1 = top left). */
public record LabelRequest(
        @NotEmpty @Size(max = 500) List<@NotNull Item> items,
        String sheet,
        Boolean showPrice,
        Boolean vatInclusive,
        Integer startAt) {

    public record Item(@NotNull UUID itemId, Integer copies) {}
}
