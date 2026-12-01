package za.co.handyflow.platform.crm.dto;

import java.util.List;
import java.util.UUID;

/** The ids behind a search and filters, for "select everything that matches". {@code total} may be more than {@code ids.size()} when it was cut. */
public record MatchingIdsResponse(List<UUID> ids, long total, boolean truncated) {}
