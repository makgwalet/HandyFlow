package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** Picks one stage or segment for a client. A null label clears the stage. */
public record InsBrokLabelPick(UUID labelId) {}
