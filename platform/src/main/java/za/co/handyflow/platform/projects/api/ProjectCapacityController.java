package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectCapacityService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

/** Who is booked how much, per week, across projects. The route is a special (non-project) one: the service limits it to what the person may see. */
@RestController
@RequestMapping("/api/v1/projects/capacity")
@RequiredArgsConstructor
@Tag(name = "Capacity")
public class ProjectCapacityController {

    private final ProjectCapacityService service;

    @GetMapping
    @PreAuthorize("hasAuthority('PM_READ')")
    @Operation(summary = "People by week with the share of their time booked, across the projects you can see")
    public ResponseEntity<ApiResponse<ProjectCapacityService.Capacity>> capacity(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) Integer weeks) {
        return ResponseEntity.ok(ApiResponse.success("Success", service.capacity(TenantContext.getTenantIdAsObject(), from, weeks)));
    }
}
