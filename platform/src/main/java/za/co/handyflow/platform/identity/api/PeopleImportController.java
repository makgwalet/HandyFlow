package za.co.handyflow.platform.identity.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.identity.application.internal.GrantCeiling;
import za.co.handyflow.platform.identity.people.PeopleCsv;
import za.co.handyflow.platform.identity.people.PeopleImports;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** Inviting people from a CSV file: check the file, look at the problems, then start. */
@RestController
@RequestMapping("/api/v1/people/imports")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('USER_INVITE')")
@Tag(name = "People import", description = "Invite many people from a file")
public class PeopleImportController {

    private final PeopleImports imports;

    @GetMapping("/template")
    @Operation(summary = "An empty file with the right headings and one example line")
    public ResponseEntity<byte[]> template() { return csv("people-template.csv", PeopleCsv.TEMPLATE); }

    @GetMapping
    @Operation(summary = "The last twenty imports, and how many rows the plan allows in one file")
    public ResponseEntity<ApiResponse<Overview>> recent() { return ok(new Overview(imports.mostRows(tenant()), imports.recent(tenant()))); }

    public record Overview(int mostRows, List<PeopleImports.Job> imports) {}

    @PostMapping
    @Operation(summary = "Check a file. Nobody is invited unless dryRun is false; then the lines without a problem go ahead at once")
    public ResponseEntity<ApiResponse<PeopleImports.Job>> check(@RequestParam("file") MultipartFile file, @RequestParam(defaultValue = "true") boolean dryRun) throws IOException {
        PeopleImports.Job job = imports.check(tenant(), TenantContext.getCurrentUserId(), GrantCeiling.callerAuthorities(), file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(dryRun ? job : imports.start(tenant(), TenantContext.getCurrentUserId(), job.id())));
    }

    @GetMapping("/{id}")
    @Operation(summary = "How far an import is, with the first 200 problems")
    public ResponseEntity<ApiResponse<PeopleImports.Job>> one(@PathVariable UUID id) { return ok(imports.get(tenant(), id)); }

    @GetMapping("/{id}/problems")
    @Operation(summary = "The lines with a problem as a file, to correct and send again")
    public ResponseEntity<byte[]> problems(@PathVariable UUID id) { return csv("people-problems.csv", imports.problemsCsv(tenant(), id)); }

    @PostMapping("/{id}/start")
    @Operation(summary = "Invite everyone whose line has no problem, in the background")
    public ResponseEntity<ApiResponse<PeopleImports.Job>> start(@PathVariable UUID id) { return ok(imports.start(tenant(), TenantContext.getCurrentUserId(), id)); }

    private static UUID tenant() { return TenantContext.getTenantIdAsObject().getValue(); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success(data)); }

    private static ResponseEntity<byte[]> csv(String name, String text) {
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).header("Content-Disposition", "attachment; filename=\"" + name + "\"").body(text.getBytes(StandardCharsets.UTF_8));
    }
}
