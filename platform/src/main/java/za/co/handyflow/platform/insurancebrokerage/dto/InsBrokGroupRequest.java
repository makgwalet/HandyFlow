package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** A new group of related clients, started with one client. */
public record InsBrokGroupRequest(String name, String groupType, UUID clientId, String memberRole) {}
