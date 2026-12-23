package za.co.handyflow.platform.warehousing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.warehousing.application.internal.WhseLabelRules;
import za.co.handyflow.platform.warehousing.application.internal.WhseLabelService;
import za.co.handyflow.platform.warehousing.application.internal.WhsePackingService;
import za.co.handyflow.platform.warehousing.application.internal.WhseZpl;

import java.util.List;
import java.util.UUID;

/** Label text (ZPL) for location, item, pallet licence plate and shipping labels. The text is returned for the user to copy or download; nothing is sent to a printer. */
@RestController
@RequestMapping("/api/v1/warehousing/labels")
@RequiredArgsConstructor
@Tag(name = "Warehousing - Labels", description = "ZPL label text and pallet licence plates")
public class WhseLabelController {

    private static final String READ = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String ISSUE = "hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
    private static final String VOID = "hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";

    private final WhseLabelService service;
    private final WhsePackingService packing;
    private final FeatureGuard featureGuard;

    public record SizeRequest(Integer widthMm, Integer heightMm, Integer dotsPerMm) {}
    public record IdsRequest(@NotNull List<UUID> ids, SizeRequest size) {}
    public record ItemsRequest(@NotNull List<UUID> ids, Integer copies, SizeRequest size) {}
    public record IssueRequest(@NotNull UUID warehouseId, @NotNull Integer count, SizeRequest size) {}
    public record VoidRequest(@NotNull String reason) {}

    private static WhseZpl.Size size(SizeRequest s, int defaultWidth, int defaultHeight) {
        return s == null ? WhseZpl.size(null, null, null, defaultWidth, defaultHeight) : WhseZpl.size(s.widthMm(), s.heightMm(), s.dotsPerMm(), defaultWidth, defaultHeight);
    }

    @PostMapping("/locations")
    @PreAuthorize(READ)
    @Operation(summary = "ZPL for location labels (code and barcode), up to 200. Default 100 x 50 mm at 8 dots per mm. Changes nothing")
    public ResponseEntity<ApiResponse<WhseLabelService.Labels>> locations(@Valid @RequestBody IdsRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.locations(TenantContext.getTenantIdAsObject(), req.ids(), size(req.size(), 100, 50))));
    }

    @PostMapping("/items")
    @PreAuthorize(READ)
    @Operation(summary = "ZPL for item labels (SKU, description, barcode), up to 200 items and 1 to 20 copies each. Changes nothing")
    public ResponseEntity<ApiResponse<WhseLabelService.Labels>> items(@Valid @RequestBody ItemsRequest req) {
        featureGuard.requireModule("warehousing");
        int copies = req.copies() == null ? 1 : req.copies();
        WhseLabelRules.checkCopies(copies);
        return ResponseEntity.ok(ApiResponse.success(service.items(TenantContext.getTenantIdAsObject(), req.ids(), copies, size(req.size(), 100, 50))));
    }

    @GetMapping("/plates")
    @PreAuthorize(READ)
    @Operation(summary = "Pallet licence plates issued (at most 500, newest number first), optionally for one warehouse or one status")
    public ResponseEntity<ApiResponse<List<WhseLabelService.Plate>>> plates(@RequestParam(required = false) UUID warehouseId, @RequestParam(required = false) String status) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.listPlates(TenantContext.getTenantIdAsObject(), warehouseId, status)));
    }

    @PostMapping("/plates/issue")
    @PreAuthorize(ISSUE)
    @Operation(summary = "Issue 1 to 200 new pallet licence plate numbers for a warehouse and return their labels. Numbers are never reused. Audited")
    public ResponseEntity<ApiResponse<WhseLabelService.IssuedPlates>> issue(@Valid @RequestBody IssueRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Plates issued", service.issuePlates(TenantContext.getTenantIdAsObject(), req.warehouseId(), req.count(), size(req.size(), 100, 150), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/plates/reprint")
    @PreAuthorize(READ)
    @Operation(summary = "Print labels again for plates already issued. A voided plate cannot be printed. Changes nothing")
    public ResponseEntity<ApiResponse<WhseLabelService.Labels>> reprint(@Valid @RequestBody IdsRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success(service.reprintPlates(TenantContext.getTenantIdAsObject(), req.ids(), size(req.size(), 100, 150))));
    }

    @PostMapping("/plates/{id}/void")
    @PreAuthorize(VOID)
    @Operation(summary = "Void a plate that was printed by mistake, with a written reason. The number is never reused. Audited")
    public ResponseEntity<ApiResponse<WhseLabelService.Plate>> voidPlate(@PathVariable UUID id, @Valid @RequestBody VoidRequest req) {
        featureGuard.requireModule("warehousing");
        return ResponseEntity.ok(ApiResponse.success("Plate voided", service.voidPlate(TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/packages/{packageId}/zpl")
    @PreAuthorize(READ)
    @Operation(summary = "ZPL shipping label for a closed package (the same data as the PDF label). Default 100 x 150 mm at 8 dots per mm. Marks the label as printed, like the PDF")
    public ResponseEntity<ApiResponse<WhseLabelService.Labels>> packageLabel(@PathVariable UUID packageId, @RequestParam(required = false) Integer widthMm,
                                                                              @RequestParam(required = false) Integer heightMm, @RequestParam(required = false) Integer dotsPerMm) {
        featureGuard.requireModule("warehousing");
        WhseZpl.Size size = WhseZpl.size(widthMm, heightMm, dotsPerMm, 100, 150);
        WhsePackingService.LabelData d = packing.label(TenantContext.getTenantIdAsObject(), packageId);
        return ResponseEntity.ok(ApiResponse.success(new WhseLabelService.Labels(1,
                WhseZpl.shipping(size, d.shipToName(), d.shipToAddress(), d.orderReference(), d.packageNo(), d.packageCount(), d.clientName(), d.grossKg()))));
    }
}
