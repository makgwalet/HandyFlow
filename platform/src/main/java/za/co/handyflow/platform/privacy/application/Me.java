package za.co.handyflow.platform.privacy.application;

import java.util.UUID;

/** The signed-in person. */
public record Me(UUID id, String name) {}
