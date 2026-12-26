package za.co.handyflow.platform.tasks.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.tasks.application.internal.TasksEmployeeService;
import za.co.handyflow.platform.tasks.application.internal.TasksPlanLimitService;

import java.util.List;
import java.util.UUID;

/** The employee on a task, and the Tasks plan limit. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Tasks - Employee link and plan limit")
public class TasksEmployeePlanController {

    private final TasksEmployeeService employees;
    private final TasksPlanLimitService planLimit;

    public record EmployeeBody(UUID employeeId) {}
    public record LimitBody(String enforcement, Integer userLimit) {}

    @PutMapping("/api/v1/tasks/{taskId}/employee")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Link a task to an employee of this company who is still employed, or clear the link with an empty employeeId. Audited")
    public ResponseEntity<ApiResponse<TasksEmployeeService.Link>> setEmployee(@PathVariable UUID taskId, @RequestBody EmployeeBody b) {
        return ResponseEntity.ok(ApiResponse.success("Saved", employees.set(TenantContext.getTenantIdAsObject(), taskId, b.employeeId(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/api/v1/tasks/{taskId}/employee")
    @PreAuthorize("hasAuthority('TASKS_READ')")
    @Operation(summary = "The employee a task is linked to, if any")
    public ResponseEntity<ApiResponse<TasksEmployeeService.Link>> employeeOf(@PathVariable UUID taskId) {
        return ResponseEntity.ok(ApiResponse.success(employees.linkOf(TenantContext.getTenantIdAsObject(), taskId)));
    }

    @GetMapping("/api/v1/tasks/employee-options")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Employees who can be linked to a task (names and job titles only, still employed), with an optional name filter")
    public ResponseEntity<ApiResponse<List<TasksEmployeeService.EmployeeOption>>> employeeOptions(@RequestParam(required = false) String q) {
        return ResponseEntity.ok(ApiResponse.success(employees.options(TenantContext.getTenantIdAsObject(), q)));
    }

    @GetMapping("/api/v1/tasks/leaver-tasks")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Open tasks linked to an employee who is no longer employed, to reassign, unlink or close. Changes nothing")
    public ResponseEntity<ApiResponse<List<TasksEmployeeService.LeaverTask>>> leaverTasks() {
        return ResponseEntity.ok(ApiResponse.success(employees.leaverTasks(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/tasks/by-employee/{employeeId}")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Open tasks linked to an employee, to reassign or close when they leave. Changes nothing")
    public ResponseEntity<ApiResponse<List<TasksEmployeeService.EmployeeTask>>> openFor(@PathVariable UUID employeeId) {
        return ResponseEntity.ok(ApiResponse.success(employees.openFor(TenantContext.getTenantIdAsObject(), employeeId)));
    }

    @GetMapping("/api/v1/tasks/plan-limit")
    @PreAuthorize("hasAuthority('TASKS_READ')")
    @Operation(summary = "The company's Tasks plan limit and where it stands. No limit unless a platform administrator set one")
    public ResponseEntity<ApiResponse<TasksPlanLimitService.View>> myLimit() {
        return ResponseEntity.ok(ApiResponse.success(planLimit.view(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/admin/tasks/tenants/{tenantId}/plan-limit")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    public ResponseEntity<ApiResponse<TasksPlanLimitService.View>> forTenant(@PathVariable UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(planLimit.view(TenantId.of(tenantId))));
    }

    @PutMapping("/api/v1/admin/tasks/tenants/{tenantId}/plan-limit")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Set a company's Tasks enforcement (OFF, MONITOR, ENFORCE) and number of people (empty = no limit). The number comes from the commercial catalogue")
    public ResponseEntity<ApiResponse<TasksPlanLimitService.View>> setLimit(@PathVariable UUID tenantId, @RequestBody LimitBody b) {
        return ResponseEntity.ok(ApiResponse.success("Saved", planLimit.set(TenantId.of(tenantId), b.enforcement(), b.userLimit(), TenantContext.getCurrentUserId())));
    }
}
