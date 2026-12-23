package za.co.handyflow.platform.crm.dto;

import java.util.List;
import java.util.UUID;

/** Existing customers the lead looks like. Empty means it can be converted straight away. */
public record ConvertCheckResponse(List<Match> matches) {
    public record Match(UUID id, String name, List<String> reasons) {}
}
