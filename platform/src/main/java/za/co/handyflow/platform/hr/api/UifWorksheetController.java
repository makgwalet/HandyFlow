package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.UifWorksheetService;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** The UIF worksheet for a month's EMP201. Contains ID numbers, so it is for people allowed to export payroll, never cached. */
@RestController
@RequestMapping("/api/v1/hr/emp201")
@RequiredArgsConstructor
@Tag(name = "UIF worksheet", description = "Monthly UIF lines per employee behind an EMP201")
public class UifWorksheetController {

    private final UifWorksheetService worksheets;

    @GetMapping("/{id}/uif-worksheet")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canExport(authentication)")
    @Operation(summary = "Download the month's UIF worksheet as a CSV, once the pay runs are finalised")
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        UifWorksheetService.Worksheet w = worksheets.build(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok()
                .header("Content-Type", "text/csv; charset=utf-8")
                .header("Content-Disposition", "attachment; filename=\"" + w.filename() + "\"")
                .header("Cache-Control", "no-store")
                .header("X-UIF-Agrees-With-EMP201", String.valueOf(w.agreesWithEmp201()))
                .body(w.csv().getBytes(StandardCharsets.UTF_8));
    }
}
