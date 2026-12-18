package za.co.handyflow.platform.tasks.dto;

import java.util.UUID;

/** A saved set of board filters. filters is the JSON the web page saved; the server only stores it. */
public record SavedFilterResponse(UUID id, String name, String filters) {}
