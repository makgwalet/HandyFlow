package za.co.handyflow.platform.desk.dto;

import java.util.List;

public record DeskSettingsResponse(String operatingProfile, List<String> ticketTypes) {}
