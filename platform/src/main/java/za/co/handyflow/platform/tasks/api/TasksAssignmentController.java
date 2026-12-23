package za.co.handyflow.platform.tasks.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.tasks.application.internal.TasksApprovalService;

import java.util.List;
import java.util.UUID;

/** The department and approver on a task. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Tasks - Department and approver")
public class TasksAssignmentController {

    private final TasksApprovalService approvals;

    public record ApproverBody(UUID approverId) {}
    public record DepartmentBody(String department) {}
    public record ReturnBody(String comment) {}

    @GetMapping("/api/v1/tasks/{taskId}/assignment")
    @PreAuthorize("hasAuthority('TASKS_READ')")
    @Operation(summary = "The department, approver and sign-off request on a task")
    public ResponseEntity<ApiResponse<TasksApprovalService.Assignment>> assignment(@PathVariable UUID taskId) {
        return ResponseEntity.ok(ApiResponse.success(approvals.assignmentOf(TenantContext.getTenantIdAsObject(), taskId)));
    }

    @PutMapping("/api/v1/tasks/{taskId}/approver")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Name the person who must sign off a task, or clear it with an empty approverId. Not the assignee. Audited")
    public ResponseEntity<ApiResponse<TasksApprovalService.Assignment>> setApprover(@PathVariable UUID taskId, @RequestBody ApproverBody b) {
        return ResponseEntity.ok(ApiResponse.success("Saved", approvals.setApprover(TenantContext.getTenantIdAsObject(), taskId, b.approverId(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/api/v1/tasks/{taskId}/request-approval")
    @PreAuthorize("hasAnyAuthority('TASKS_CONTRIBUTE','TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Say a task is ready for its approver to sign off. Audited")
    public ResponseEntity<ApiResponse<TasksApprovalService.Assignment>> requestApproval(@PathVariable UUID taskId) {
        return ResponseEntity.ok(ApiResponse.success("Sent", approvals.requestApproval(TenantContext.getTenantIdAsObject(), taskId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/api/v1/tasks/{taskId}/return-approval")
    @PreAuthorize("hasAnyAuthority('TASKS_CONTRIBUTE','TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "The approver sends a task back with a comment (5 to 2000 characters): the sign-off request is cleared, the comment is added to the task and the assignee is told. Only the approver or a Tasks administrator. Audited")
    public ResponseEntity<ApiResponse<TasksApprovalService.Assignment>> returnApproval(@PathVariable UUID taskId, @RequestBody ReturnBody b) {
        return ResponseEntity.ok(ApiResponse.success("Sent back", approvals.returnForChanges(TenantContext.getTenantIdAsObject(), taskId, b.comment(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/api/v1/tasks/waiting-for-me")
    @PreAuthorize("hasAuthority('TASKS_READ')")
    @Operation(summary = "Open tasks waiting for my sign-off")
    public ResponseEntity<ApiResponse<List<TasksApprovalService.Waiting>>> waiting() {
        return ResponseEntity.ok(ApiResponse.success(approvals.waitingFor(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/api/v1/tasks/{taskId}/department")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Say which HR department a task is for, or clear it with an empty department. Audited")
    public ResponseEntity<ApiResponse<TasksApprovalService.Assignment>> setDepartment(@PathVariable UUID taskId, @RequestBody DepartmentBody b) {
        return ResponseEntity.ok(ApiResponse.success("Saved", approvals.setDepartment(TenantContext.getTenantIdAsObject(), taskId, b.department(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/api/v1/tasks/department-options")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Departments that can be chosen (those of employees still employed)")
    public ResponseEntity<ApiResponse<List<String>>> departmentOptions() {
        return ResponseEntity.ok(ApiResponse.success(approvals.departmentOptions(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/api/v1/tasks/by-department")
    @PreAuthorize("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")
    @Operation(summary = "Open tasks for a department. Changes nothing")
    public ResponseEntity<ApiResponse<List<TasksApprovalService.DepartmentTask>>> byDepartment(@RequestParam String name) {
        return ResponseEntity.ok(ApiResponse.success(approvals.openForDepartment(TenantContext.getTenantIdAsObject(), name)));
    }
}
