package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Rooms (chairs, bays, treatment rooms) a booking can need. */
public final class RoomDtos {

    private RoomDtos() {}

    public record RoomResponse(UUID id, String name, boolean active) {}

    public record SaveRoomRequest(@NotBlank @Size(max = 100) String name, Boolean active) {}
}
