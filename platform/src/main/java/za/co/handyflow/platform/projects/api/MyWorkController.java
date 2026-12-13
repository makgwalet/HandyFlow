package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.projects.application.internal.MyWorkRules;
import za.co.handyflow.platform.projects.application.internal.MyWorkRules.Bucket;
import za.co.handyflow.platform.projects.application.internal.MyWorkRules.Item;
import za.co.handyflow.platform.projects.application.internal.MyWorkService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** What is waiting on the signed-in person across all running projects. Only their own assignments. */
@RestController
@RequestMapping("/api/v1/projects/my-work")
@RequiredArgsConstructor
@Tag(name = "My work", description = "Tasks, snags, RFIs, issues and actions assigned to you")
public class MyWorkController {

    private final MyWorkService service;

    public record MyWork(long overdue, long today, long soon, long total, List<Item> items) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PM_READ')")
    @Operation(summary = "Your open work, most urgent first")
    public ResponseEntity<ApiResponse<MyWork>> mine() {
        List<Item> items = service.forUser(TenantContext.getTenantIdAsObject().getValue(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Success", new MyWork(
                MyWorkRules.count(items, Bucket.OVERDUE), MyWorkRules.count(items, Bucket.TODAY),
                MyWorkRules.count(items, Bucket.SOON), items.size(), items)));
    }
}
