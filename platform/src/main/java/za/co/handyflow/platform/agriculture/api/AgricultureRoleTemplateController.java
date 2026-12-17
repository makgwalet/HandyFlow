package za.co.handyflow.platform.agriculture.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.agriculture.application.internal.AgricultureRoleTemplates;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;

@Tag(name = "Agriculture - Role templates")
@RestController
@RequestMapping("/api/v1/agriculture/role-templates")
public class AgricultureRoleTemplateController {

    public record TemplateInfo(String key, String name, String description, List<String> permissions) {}

    @GetMapping
    @PreAuthorize("hasAuthority('AGRICULTURE_ADMIN')")
    @Operation(summary = "Starting-point role templates for Agriculture",
            description = "Pick one when creating a role, then adjust. Nothing is applied to anyone.")
    public ResponseEntity<ApiResponse<List<TemplateInfo>>> list() {
        return ResponseEntity.ok(ApiResponse.success(AgricultureRoleTemplates.list().stream()
                .map(t -> new TemplateInfo(t.key(), t.name(), t.description(), t.permissions().stream().sorted().toList()))
                .toList()));
    }
}
