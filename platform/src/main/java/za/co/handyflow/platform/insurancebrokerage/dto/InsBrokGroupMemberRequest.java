package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

public record InsBrokGroupMemberRequest(UUID clientId, String memberRole) {}
