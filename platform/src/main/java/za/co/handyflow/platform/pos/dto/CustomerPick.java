package za.co.handyflow.platform.pos.dto;

import java.util.UUID;

/** A CRM customer offered at the till. {@code blocked} is a warning only; whether a blocked customer may buy is OD-10. */
public record CustomerPick(UUID id, String name, String email, String phone, boolean blocked) {}
