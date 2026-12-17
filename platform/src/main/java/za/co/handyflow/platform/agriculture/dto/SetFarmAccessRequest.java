package za.co.handyflow.platform.agriculture.dto;

import java.util.List;

/** {@code restricted} false clears the list and gives the user every farm. When true, {@code farmIds} are the only farms they may use (empty means none). */
public record SetFarmAccessRequest(boolean restricted, List<java.util.UUID> farmIds) {}
