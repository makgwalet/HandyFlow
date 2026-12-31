package za.co.handyflow.platform.ap.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** One thing somebody did to a bill. {@code changes}: each field that changed, old value first. */
public record BillEventResponse(String event, String actorName, Map<String, List<String>> changes, String reason, Instant at) {}
