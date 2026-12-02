package za.co.handyflow.platform.desk.dto;

import java.util.UUID;

/** A category as the category screen shows it: including whether it is switched off and how many tickets use it. */
public record DeskCategoryAdminResponse(UUID id, String name, String description, String color, int sortOrder, boolean active, long ticketCount) {}
