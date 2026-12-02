package za.co.handyflow.platform.desk.dto;

import java.time.Instant;

public record SlaEventDto(String clock, String kind, int percent, Instant at) {}
