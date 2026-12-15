package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.application.internal.BookingRoomService;
import za.co.handyflow.platform.bookings.dto.RoomDtos.RoomResponse;
import za.co.handyflow.platform.bookings.dto.RoomDtos.SaveRoomRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Rooms (chairs, bays, treatment rooms) and which of them each service needs. */
@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
@Tag(name = "Bookings - Rooms")
public class BookingRoomsController {

    private final BookingRoomService rooms;
    private final FeatureGuard featureGuard;

    @GetMapping("/rooms")
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "List the rooms")
    public ResponseEntity<ApiResponse<List<RoomResponse>>> list() {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success("Success", rooms.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/rooms")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Add a room")
    public ResponseEntity<ApiResponse<RoomResponse>> create(@Valid @RequestBody SaveRoomRequest req) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.status(201).body(ApiResponse.success("Room added", rooms.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/rooms/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Rename a room or switch it on or off (a room that is switched off is not offered for new bookings)")
    public ResponseEntity<ApiResponse<RoomResponse>> update(@PathVariable UUID id, @Valid @RequestBody SaveRoomRequest req) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success("Room saved", rooms.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/services/{id}/rooms")
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "The rooms this service needs (none ticked = the service needs no room)")
    public ResponseEntity<ApiResponse<List<UUID>>> serviceRooms(@PathVariable UUID id) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success("Success", rooms.serviceRooms(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/services/{id}/rooms")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Set which rooms this service needs")
    public ResponseEntity<ApiResponse<Void>> setServiceRooms(@PathVariable UUID id,
                                                             @RequestBody @jakarta.validation.constraints.Size(max = 50) List<UUID> roomIds) {
        featureGuard.requireModule("bookings");
        rooms.setServiceRooms(TenantContext.getTenantIdAsObject(), id, roomIds);
        return ResponseEntity.ok(ApiResponse.success("Rooms saved", null));
    }
}
