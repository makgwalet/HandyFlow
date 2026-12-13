package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.projects.application.internal.ProjectRoleTemplates;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;

@RestController
@RequestMapping("/api/v1/projects/role-templates")
@Tag(name = "Projects - Role templates")
public class ProjectRoleTemplateController {

    public record TemplateInfo(String key, String name, String description, List<String> permissions) {}
    public record ConflictInfo(String a, String b, String why) {}
    public record Catalogue(List<TemplateInfo> templates, List<ConflictInfo> conflicts) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PM_ADMIN')")
    @Operation(summary = "Starting-point role templates for Projects",
            description = "Pick one when creating a role, then adjust. Also lists permission pairs one person should not hold together.")
    public ResponseEntity<ApiResponse<Catalogue>> list() {
        var templates = ProjectRoleTemplates.list().stream()
                .map(t -> new TemplateInfo(t.key(), t.name(), t.description(), t.permissions().stream().sorted().toList())).toList();
        var conflicts = ProjectRoleTemplates.conflicts().stream()
                .map(c -> new ConflictInfo(c.a(), c.b(), c.why())).toList();
        return ResponseEntity.ok(ApiResponse.success(new Catalogue(templates, conflicts)));
    }
}
