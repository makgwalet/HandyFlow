package za.co.handyflow.platform.measures.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.measures.api.MeasureViews.Definition;
import za.co.handyflow.platform.measures.api.MeasureViews.One;
import za.co.handyflow.platform.measures.api.MeasureViews.PeriodView;
import za.co.handyflow.platform.measures.application.Catalogue;
import za.co.handyflow.platform.measures.application.MeasureDesk;
import za.co.handyflow.platform.measures.application.MeasureDesk.Pick;
import za.co.handyflow.platform.measures.application.Periods;
import za.co.handyflow.platform.measures.application.Records;
import za.co.handyflow.platform.measures.application.Reports;
import za.co.handyflow.platform.measures.application.Schedules;
import za.co.handyflow.platform.measures.application.Viewer;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.Measure;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * The measures: what they are, their figures, the records behind them, and reports. Each measure has rights of its own, so they are asked for in the service
 * ({@code Catalogue.require}); the figures and the records are limited to the branches of the person there too.
 */
@RestController
@RequestMapping("/api/v1/measures")
@RequiredArgsConstructor
@Tag(name = "Measures", description = "Figures, the records behind them, and reports")
public class MeasureController {

    /** @param from with to: two days in place of a named period. @param part only this group */
    public record Ask(String period, LocalDate from, LocalDate to, UUID unit, String part) {}
    public record Link(String path) {}

    private final MeasureDesk desk;
    private final Reports reports;
    private final Schedules schedules;

    static Definition definition(Measure m) { return Definition.of(m, c -> true); }
    static List<PeriodView> periods() { return Arrays.stream(Periods.values()).map(p -> new PeriodView(p.name(), p.label)).toList(); }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Every measure this person may see, with its question, source, unit and whom it covers")
    public ResponseEntity<ApiResponse<List<Definition>>> all() { Viewer who = Viewer.signedIn(); return ok(desk.available(who).stream().map(m -> Definition.of(m, desk.columns(who, m)::contains)).toList()); }

    @GetMapping("/units")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The branches and other units that a figure can be limited to")
    public ResponseEntity<ApiResponse<List<Catalogue.Unit>>> units() { return ok(desk.units(Viewer.signedIn())); }

    @GetMapping("/{key}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "One figure with its groups. Give period, or from and to")
    public ResponseEntity<ApiResponse<One>> one(@PathVariable String key, @RequestParam(required = false) String period, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) UUID unit) {
        Viewer who = Viewer.signedIn();
        Measure m = desk.measure(who, key);
        return ok(new One(Definition.of(m, desk.columns(who, m)::contains), desk.figure(who, key, new Pick(period, from, to, unit)), "ZAR"));
    }

    @GetMapping("/{key}/records")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The records behind the figure, a page at a time. part: only one group")
    public ResponseEntity<ApiResponse<ListPage<Records.Line>>> records(@PathVariable String key, @RequestParam(required = false) String period, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) UUID unit, @RequestParam(required = false) String part, ListRequest page) {
        return ok(desk.records(Viewer.signedIn(), key, new Pick(period, from, to, unit), part, page));
    }

    // ── Reports ─────────────────────────────────────────────────────────────────────────────────────────────────────

    @PostMapping("/{key}/reports")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The records as a CSV file. 200: it is ready. 202: more than 5 000 records or 10 seconds; it is made in the background and a notice says when it is ready")
    public ResponseEntity<ApiResponse<Reports.Report>> ask(@PathVariable String key, @RequestBody Ask body) {
        Reports.Report r = desk.report(Viewer.signedIn(), key, new Pick(body.period(), body.from(), body.to(), body.unit()), body.part());
        return ResponseEntity.status(r.state().equals("READY") ? HttpStatus.OK : HttpStatus.ACCEPTED).body(ApiResponse.success(r.state().equals("READY") ? "Your report is ready" : "Your report is being made. You get a notice when it is ready", r));
    }

    @GetMapping("/reports")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "My reports, the newest first")
    public ResponseEntity<ApiResponse<List<Reports.Report>>> reports() { return ok(reports.list(Viewer.signedIn())); }

    @PostMapping("/reports/{id}/link")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "A download link that works for five minutes")
    public ResponseEntity<ApiResponse<Link>> link(@PathVariable UUID id) { return ok(new Link(reports.link(Viewer.signedIn(), id))); }

    @DeleteMapping("/reports/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Remove one of my reports and its file")
    public ResponseEntity<ApiResponse<List<Reports.Report>>> remove(@PathVariable UUID id) { reports.remove(Viewer.signedIn(), id); return reports(); }

    // ── Schedules ───────────────────────────────────────────────────────────────────────────────────────────────────

    @GetMapping("/schedules")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "The schedules I made or receive; all of them for somebody who manages the settings")
    public ResponseEntity<ApiResponse<List<Schedules.Schedule>>> schedules() { return ok(schedules.list(Viewer.signedIn())); }

    @GetMapping("/schedules/people")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Who can be sent this measure: active people with the right to it")
    public ResponseEntity<ApiResponse<List<Schedules.Person>>> people(@RequestParam String measure) { return ok(schedules.candidates(Viewer.signedIn(), measure)); }

    @PostMapping("/schedules")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "A report that comes by itself. For others you need the right to manage the settings. The rights of each person are asked for again every time")
    public ResponseEntity<ApiResponse<Schedules.Schedule>> add(@RequestBody Schedules.Save body) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Schedule saved", schedules.add(Viewer.signedIn(), body))); }

    @PutMapping("/schedules/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Change a schedule of mine, or anybody's with the right to manage the settings")
    public ResponseEntity<ApiResponse<Schedules.Schedule>> change(@PathVariable UUID id, @RequestBody Schedules.Save body) { return ok(schedules.change(Viewer.signedIn(), id, body)); }

    @DeleteMapping("/schedules/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Remove a schedule. The reports it made stay until they are seven days old")
    public ResponseEntity<ApiResponse<List<Schedules.Schedule>>> removeSchedule(@PathVariable UUID id) { schedules.remove(Viewer.signedIn(), id); return schedules(); }

    @PostMapping("/schedules/{id}/leave")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Do not send this one to me any more")
    public ResponseEntity<ApiResponse<List<Schedules.Schedule>>> leave(@PathVariable UUID id) { schedules.leave(Viewer.signedIn(), id); return schedules(); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success("OK", data)); }
}
