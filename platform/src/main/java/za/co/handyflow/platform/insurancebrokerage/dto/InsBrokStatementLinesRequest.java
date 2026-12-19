package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Many statement lines read from an insurer's file, added together or not at all. */
public record InsBrokStatementLinesRequest(@NotEmpty @Size(max = 500) List<@Valid InsBrokStatementLineRequest> lines) {}
