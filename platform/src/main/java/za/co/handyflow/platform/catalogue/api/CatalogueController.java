package za.co.handyflow.platform.catalogue.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueStructureService;
import za.co.handyflow.platform.catalogue.application.internal.CataloguePricingService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueVariantService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueDashboardService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueImportService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueBulkService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueApprovalService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueQualityService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueMediaService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueBundleService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueChannelService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueSyncService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueReportService;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueEnrichmentService;
import za.co.handyflow.platform.catalogue.domain.model.ItemApprovalStatus;
import za.co.handyflow.platform.catalogue.domain.model.ImportRules;
import za.co.handyflow.platform.catalogue.domain.model.PriceChangeStatus;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueService.Caller;
import za.co.handyflow.platform.catalogue.application.internal.CatalogueService.ItemFilter;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItemStatus;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItemType;
import za.co.handyflow.platform.catalogue.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.UserContext;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Catalogue endpoints. SETTINGS_MANAGE still opens reading, editing and archiving, so existing roles keep their
 * access. It does NOT open prices: cost visibility and changes need CATALOGUE_PRICE_READ / CATALOGUE_PRICE_WRITE,
 * which are assigned explicitly (owner decision: managing settings is separate from commercial control).
 */
@RestController
@RequestMapping("/api/v1/catalogue")
@RequiredArgsConstructor
@Tag(name = "Product Catalogue", description = "Manage your product and service catalogue")
public class CatalogueController {

    private static final String PICK = "hasAnyAuthority('INVOICE_CREATE','POS_READ','POS_MANAGE','POS_SELL','CATALOGUE_READ','CATALOGUE_WRITE','SETTINGS_MANAGE',"
            + CataloguePermissions.ANY_CATALOGUE_ROLE + ")";
    // Anyone who could see items before (invoicing, POS) can still see the list, even if their role predates CATALOGUE_READ.
    private static final String READ = "hasAnyAuthority('CATALOGUE_READ','CATALOGUE_WRITE','SETTINGS_MANAGE','INVOICE_CREATE','POS_READ','POS_MANAGE',"
            + CataloguePermissions.ANY_CATALOGUE_ROLE + ")";
    private static final String WRITE = "hasAnyAuthority('CATALOGUE_WRITE','SETTINGS_MANAGE')";
    private static final String ARCHIVE = "hasAnyAuthority('CATALOGUE_ARCHIVE','SETTINGS_MANAGE')";

    private static final String IMPORT = "hasAnyAuthority('CATALOGUE_IMPORT','SETTINGS_MANAGE')";
    private static final String EXPORT = "hasAnyAuthority('CATALOGUE_EXPORT','SETTINGS_MANAGE')";

    private static final String PUBLISH = "hasAnyAuthority('CATALOGUE_PUBLISH','SETTINGS_MANAGE')";
    private static final String APPROVE = "hasAuthority('CATALOGUE_APPROVE')";
    private static final String APPROVAL_VIEW = "hasAnyAuthority('CATALOGUE_APPROVE','CATALOGUE_WRITE','SETTINGS_MANAGE')";

    private static final String ADMIN = "hasAuthority('CATALOGUE_ADMIN')";
    private static final String PRICE_WRITE = "hasAuthority('CATALOGUE_PRICE_WRITE')";
    private static final String PRICE_DECIDE = "hasAuthority('CATALOGUE_PRICE_APPROVE')";
    private static final String PRICE_QUEUE = "hasAnyAuthority('CATALOGUE_PRICE_APPROVE','CATALOGUE_PRICE_READ','CATALOGUE_PRICE_WRITE')";

    private final CatalogueService catalogueService;
    private final CatalogueStructureService structureService;
    private final CataloguePricingService pricingService;
    private final CatalogueVariantService variantService;
    private final CatalogueDashboardService dashboardService;
    private final CatalogueImportService importService;
    private final za.co.handyflow.platform.catalogue.application.internal.CataloguePriceSheetService priceSheetService;
    private final za.co.handyflow.platform.catalogue.application.internal.CatalogueLabelService labelService;
    private final za.co.handyflow.platform.catalogue.application.internal.CatalogueBarcodeService barcodeService;
    private final za.co.handyflow.platform.catalogue.application.internal.CataloguePackService packService;
    private final za.co.handyflow.platform.catalogue.application.internal.CatalogueProductSheetService productSheetService;
    private final za.co.handyflow.platform.catalogue.application.internal.CatalogueEntitlements entitlementService;
    private final CatalogueBulkService bulkService;
    private final CatalogueApprovalService approvalService;
    private final CatalogueQualityService qualityService;
    private final CatalogueMediaService mediaService;
    private final CatalogueBundleService bundleService;
    private final CatalogueChannelService channelService;
    private final CatalogueSyncService syncService;
    private final CatalogueReportService reportService;
    private final CatalogueEnrichmentService enrichmentService;

    /** What the signed-in user may do, from their authorities. */
    private static Caller caller(Authentication auth) {
        Set<String> a = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        boolean admin = a.contains("SETTINGS_MANAGE");
        return new Caller(currentUserOrNull(),
                a.contains("CATALOGUE_PRICE_READ"),
                a.contains("CATALOGUE_PRICE_WRITE"),
                admin || a.contains("CATALOGUE_ARCHIVE"),
                a.contains("CATALOGUE_PRICE_APPROVE"),
                a.contains("CATALOGUE_APPROVE"));
    }

    /** Read-only "view as" tokens carry no user id; reads still work and writes are not allowed for them anyway. */
    private static UUID currentUserOrNull() {
        try { return UserContext.getCurrentUserId(); } catch (IllegalStateException e) { return null; }
    }

    // ── Items ────────────────────────────────────────────────────────────────

    @GetMapping("/items")
    @PreAuthorize(PICK)
    @Operation(summary = "Sellable items for pickers", description = "Active items only, matched on name, SKU, barcode or brand. Empty query returns all.")
    public ResponseEntity<ApiResponse<List<CatalogueItemSummary>>> searchItems(@RequestParam(required = false) String query) {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.searchItems(TenantContext.getTenantIdAsObject(), query)));
    }

    @GetMapping("/items/search")
    @PreAuthorize(READ)
    @Operation(summary = "Catalogue list", description = "Paged, filtered, sorted. Includes items in every status.")
    public ResponseEntity<ApiResponse<Page<CatalogueItemResponse>>> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) CatalogueItemStatus status,
            @RequestParam(required = false) CatalogueItemType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "false") boolean desc,
            Authentication auth) {
        var out = catalogueService.listItems(TenantContext.getTenantIdAsObject(), new ItemFilter(q, categoryId, status, type), page, size, sort, desc, caller(auth));
        return ResponseEntity.ok(ApiResponse.success(out));
    }

    @GetMapping("/items/{id}")
    @PreAuthorize(READ)
    @Operation(summary = "One catalogue item")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> getItem(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.getItem(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    @GetMapping("/items/{id}/history")
    @PreAuthorize(READ)
    @Operation(summary = "Change history of an item")
    public ResponseEntity<ApiResponse<Page<CatalogueHistoryResponse>>> history(
            @PathVariable UUID id, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.history(TenantContext.getTenantIdAsObject(), id, page, size, caller(auth))));
    }

    @PostMapping("/items")
    @PreAuthorize(WRITE)
    @Operation(summary = "Create a catalogue item")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> createItem(@Valid @RequestBody CreateItemRequest request, Authentication auth) {
        var item = catalogueService.createItem(TenantContext.getTenantIdAsObject(), request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Item created", item));
    }

    @PutMapping("/items/{id}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Update a catalogue item")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> updateItem(
            @PathVariable UUID id, @Valid @RequestBody CreateItemRequest request, Authentication auth) {
        var item = catalogueService.updateItem(TenantContext.getTenantIdAsObject(), id, request, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Item updated", item));
    }

    @PostMapping("/items/{id}/status")
    @PreAuthorize(WRITE)
    @Operation(summary = "Move an item through its lifecycle", description = "Suspending, discontinuing and archiving need a reason; the last two need the archive permission.")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> changeStatus(
            @PathVariable UUID id, @Valid @RequestBody ItemStatusRequest request, Authentication auth) {
        var item = catalogueService.changeStatus(TenantContext.getTenantIdAsObject(), id, request, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Status changed", item));
    }

    @DeleteMapping("/items/{id}")
    @PreAuthorize(ARCHIVE)
    @Operation(summary = "Soft delete a catalogue item")
    public ResponseEntity<ApiResponse<Void>> deleteItem(@PathVariable UUID id, Authentication auth) {
        catalogueService.softDeleteItem(TenantContext.getTenantIdAsObject(), id, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Item deleted", null));
    }

    @GetMapping("/items/deleted")
    @PreAuthorize(ARCHIVE)
    @Operation(summary = "Deleted items that can be restored (newest first, up to 200)")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.catalogue.dto.DeletedItemResponse>>> deletedItems() {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.deletedItems(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping(value = "/items/{id}/sheet.pdf", produces = "application/pdf")
    @PreAuthorize(READ)
    @Operation(summary = "A sales sheet for one item as a PDF", description = "Picture, description, attributes, options, package parts and pack sizes. vat=incl adds VAT (VAT-registered companies only). Never includes cost.")
    public ResponseEntity<byte[]> productSheet(@PathVariable UUID id, @RequestParam(defaultValue = "excl") String vat) {
        byte[] pdf = productSheetService.pdf(TenantContext.getTenantIdAsObject(), id, "incl".equalsIgnoreCase(vat));
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"product-sheet.pdf\"")
                .header("Content-Type", "application/pdf").body(pdf);
    }

    @GetMapping("/items/{id}/barcodes")
    @PreAuthorize(READ)
    @Operation(summary = "An item's extra barcodes")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.catalogue.dto.ItemBarcodeResponse>>> barcodes(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(barcodeService.list(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/items/{id}/barcodes")
    @PreAuthorize(WRITE)
    @Operation(summary = "Add an extra barcode, or make an in-store one (generate=true)")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.catalogue.dto.ItemBarcodeResponse>> addBarcode(@PathVariable UUID id,
            @Valid @RequestBody za.co.handyflow.platform.catalogue.dto.ItemBarcodeRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Barcode added", barcodeService.add(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @DeleteMapping("/items/{id}/barcodes/{barcodeId}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Remove an extra barcode")
    public ResponseEntity<ApiResponse<Void>> removeBarcode(@PathVariable UUID id, @PathVariable UUID barcodeId, Authentication auth) {
        barcodeService.remove(TenantContext.getTenantIdAsObject(), id, barcodeId, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Barcode removed", null));
    }

    @GetMapping("/plan")
    @PreAuthorize(READ)
    @Operation(summary = "The Catalogue plan: tier, item count against the cap, and what it includes")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.catalogue.application.internal.CatalogueEntitlements.Status>> plan() {
        return ResponseEntity.ok(ApiResponse.success(entitlementService.status(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/items/{id}/packs")
    @PreAuthorize(READ)
    @Operation(summary = "An item's pack sizes (box of 12, case of 48)")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.catalogue.dto.ItemPackResponse>>> packs(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(packService.list(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    @PostMapping("/items/{id}/packs")
    @PreAuthorize(WRITE)
    @Operation(summary = "Add a pack size; a pack price needs the price permission")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.catalogue.dto.ItemPackResponse>> addPack(@PathVariable UUID id,
            @Valid @RequestBody za.co.handyflow.platform.catalogue.dto.ItemPackRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Pack added", packService.add(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @DeleteMapping("/items/{id}/packs/{packId}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Remove a pack size")
    public ResponseEntity<ApiResponse<Void>> removePack(@PathVariable UUID id, @PathVariable UUID packId, Authentication auth) {
        packService.remove(TenantContext.getTenantIdAsObject(), id, packId, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Pack removed", null));
    }

    @PostMapping("/items/{id}/restore")
    @PreAuthorize(ARCHIVE)
    @Operation(summary = "Restore a deleted item as a draft")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> restoreItem(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Item restored", catalogueService.restoreItem(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    // ── Categories ───────────────────────────────────────────────────────────

    @GetMapping("/categories")
    @PreAuthorize(PICK)
    @Operation(summary = "List all categories", description = "With the number of live items in each.")
    public ResponseEntity<ApiResponse<List<CategoryResponse>>> getCategories() {
        return ResponseEntity.ok(ApiResponse.success(catalogueService.getCategories(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/categories")
    @PreAuthorize(WRITE)
    @Operation(summary = "Create a category")
    public ResponseEntity<ApiResponse<CategoryResponse>> createCategory(@Valid @RequestBody CreateCategoryRequest request, Authentication auth) {
        var category = catalogueService.createCategory(TenantContext.getTenantIdAsObject(), request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Category created", category));
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Update a category")
    public ResponseEntity<ApiResponse<CategoryResponse>> updateCategory(
            @PathVariable UUID id, @Valid @RequestBody CreateCategoryRequest request, Authentication auth) {
        var category = catalogueService.updateCategory(TenantContext.getTenantIdAsObject(), id, request, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Category updated", category));
    }

    @DeleteMapping("/categories/{id}")
    @PreAuthorize(ARCHIVE)
    @Operation(summary = "Delete an empty category", description = "Refused while the category still has items.")
    public ResponseEntity<ApiResponse<Void>> deleteCategory(@PathVariable UUID id, Authentication auth) {
        catalogueService.deleteCategory(TenantContext.getTenantIdAsObject(), id, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Category deleted", null));
    }

    // ── Units of measure ─────────────────────────────────────────────────────

    @GetMapping("/units")
    @PreAuthorize(PICK)
    @Operation(summary = "Units of measure", description = "A tenant with none yet gets the standard set.")
    public ResponseEntity<ApiResponse<List<CatalogueUnitResponse>>> getUnits() {
        return ResponseEntity.ok(ApiResponse.success(structureService.listUnits(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/units")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Add a unit of measure")
    public ResponseEntity<ApiResponse<CatalogueUnitResponse>> createUnit(@Valid @RequestBody CatalogueUnitRequest request, Authentication auth) {
        var unit = structureService.createUnit(TenantContext.getTenantIdAsObject(), request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Unit created", unit));
    }

    @PutMapping("/units/{id}")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Edit a unit", description = "Name, kind, decimals and on/off. The code cannot change.")
    public ResponseEntity<ApiResponse<CatalogueUnitResponse>> updateUnit(
            @PathVariable UUID id, @Valid @RequestBody CatalogueUnitRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Unit updated", structureService.updateUnit(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @DeleteMapping("/units/{id}")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Delete an unused unit", description = "Refused while items use it; switch it off instead.")
    public ResponseEntity<ApiResponse<Void>> deleteUnit(@PathVariable UUID id, Authentication auth) {
        structureService.deleteUnit(TenantContext.getTenantIdAsObject(), id, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Unit deleted", null));
    }

    // ── Attribute definitions ────────────────────────────────────────────────

    @GetMapping("/attributes")
    @PreAuthorize(READ)
    @Operation(summary = "Attribute definitions", description = "All of them; an item gets those of its category, the categories above it, and the global ones.")
    public ResponseEntity<ApiResponse<List<CatalogueAttributeResponse>>> getAttributes() {
        return ResponseEntity.ok(ApiResponse.success(structureService.listDefinitions(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/attributes")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Add an attribute definition")
    public ResponseEntity<ApiResponse<CatalogueAttributeResponse>> createAttribute(@Valid @RequestBody CatalogueAttributeRequest request, Authentication auth) {
        var d = structureService.createDefinition(TenantContext.getTenantIdAsObject(), request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Attribute created", d));
    }

    @PutMapping("/attributes/{id}")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Edit an attribute definition", description = "Code, type and category are fixed once created.")
    public ResponseEntity<ApiResponse<CatalogueAttributeResponse>> updateAttribute(
            @PathVariable UUID id, @Valid @RequestBody CatalogueAttributeRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Attribute updated", structureService.updateDefinition(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @DeleteMapping("/attributes/{id}")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Delete an attribute that has no values", description = "Refused while items hold a value; switch it off instead.")
    public ResponseEntity<ApiResponse<Void>> deleteAttribute(@PathVariable UUID id, Authentication auth) {
        structureService.deleteDefinition(TenantContext.getTenantIdAsObject(), id, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Attribute deleted", null));
    }
    // ── Pricing ──────────────────────────────────────────────────────────────

    @GetMapping("/price-lists")
    @PreAuthorize(READ)
    @Operation(summary = "Price lists", description = "The default (Retail) list is created the first time this is called.")
    public ResponseEntity<ApiResponse<List<CataloguePriceListResponse>>> getPriceLists() {
        return ResponseEntity.ok(ApiResponse.success(pricingService.lists(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/price-lists")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Add a price list")
    public ResponseEntity<ApiResponse<CataloguePriceListResponse>> createPriceList(@Valid @RequestBody CataloguePriceListRequest request, Authentication auth) {
        var l = pricingService.createList(TenantContext.getTenantIdAsObject(), request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Price list created", l));
    }

    @PutMapping("/price-lists/{id}")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Edit a price list", description = "Name, order and on/off. The code cannot change.")
    public ResponseEntity<ApiResponse<CataloguePriceListResponse>> updatePriceList(
            @PathVariable UUID id, @Valid @RequestBody CataloguePriceListRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Price list updated", pricingService.updateList(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @DeleteMapping("/price-lists/{id}")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Delete a price list with no price history")
    public ResponseEntity<ApiResponse<Void>> deletePriceList(@PathVariable UUID id, Authentication auth) {
        pricingService.deleteList(TenantContext.getTenantIdAsObject(), id, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Price list deleted", null));
    }

    @GetMapping("/settings")
    @PreAuthorize(READ)
    @Operation(summary = "Catalogue settings of this tenant")
    public ResponseEntity<ApiResponse<CatalogueSettingsResponse>> getSettings() {
        return ResponseEntity.ok(ApiResponse.success(pricingService.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize(ADMIN)
    @Operation(summary = "Turn price-change approval and item approval on or off for this tenant")
    public ResponseEntity<ApiResponse<CatalogueSettingsResponse>> updateSettings(@RequestBody CatalogueSettingsRequest request, Authentication auth) {
        if (request.priceApprovalRequired() == null && request.itemApprovalRequired() == null) throw new IllegalArgumentException("Choose a setting to change.");
        var tenant = TenantContext.getTenantIdAsObject();
        var caller = caller(auth);
        CatalogueSettingsResponse out = pricingService.settings(tenant);
        if (request.priceApprovalRequired() != null) out = pricingService.setApprovalRequired(tenant, request.priceApprovalRequired(), caller);
        if (request.itemApprovalRequired() != null) out = pricingService.setItemApprovalRequired(tenant, request.itemApprovalRequired(), caller);
        return ResponseEntity.ok(ApiResponse.success("Settings saved", out));
    }

    @GetMapping("/items/{id}/pricing")
    @PreAuthorize(PRICE_QUEUE)
    @Operation(summary = "Prices of one item on every list, with cost, margin and open changes")
    public ResponseEntity<ApiResponse<ItemPricingResponse>> itemPricing(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(pricingService.pricing(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    @GetMapping("/items/{id}/price-changes")
    @PreAuthorize(PRICE_QUEUE)
    @Operation(summary = "Price history of one item")
    public ResponseEntity<ApiResponse<List<PriceChangeResponse>>> priceHistory(@PathVariable UUID id, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(pricingService.itemHistory(TenantContext.getTenantIdAsObject(), id, size, caller(auth))));
    }

    @PostMapping("/items/{id}/price-changes")
    @PreAuthorize(PRICE_WRITE)
    @Operation(summary = "Propose a price change", description = "Waits for approval when the tenant requires it; otherwise applied or scheduled at once.")
    public ResponseEntity<ApiResponse<PriceChangeResponse>> proposePrice(@PathVariable UUID id, @Valid @RequestBody PriceChangeRequest request, Authentication auth) {
        var c = pricingService.propose(TenantContext.getTenantIdAsObject(), id, request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Price change recorded", c));
    }

    @PutMapping("/items/{id}/min-price")
    @PreAuthorize(PRICE_WRITE)
    @Operation(summary = "Set or clear the minimum price of an item")
    public ResponseEntity<ApiResponse<ItemPricingResponse>> minPrice(@PathVariable UUID id, @RequestBody MinPriceRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Minimum price saved", pricingService.setMinPrice(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @GetMapping("/price-changes")
    @PreAuthorize(PRICE_QUEUE)
    @Operation(summary = "Price changes by status", description = "PENDING is the approval queue, SCHEDULED the changes waiting for their date.")
    public ResponseEntity<ApiResponse<List<PriceChangeResponse>>> priceQueue(@RequestParam(defaultValue = "PENDING") PriceChangeStatus status, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(pricingService.queue(TenantContext.getTenantIdAsObject(), status, caller(auth))));
    }

    @PostMapping("/price-changes/{id}/approve")
    @PreAuthorize(PRICE_DECIDE)
    @Operation(summary = "Approve a price change", description = "Never the person who proposed it.")
    public ResponseEntity<ApiResponse<PriceChangeResponse>> approvePrice(@PathVariable UUID id, @RequestBody(required = false) PriceDecisionRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Price change approved", pricingService.approve(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @PostMapping("/price-changes/{id}/reject")
    @PreAuthorize(PRICE_DECIDE)
    @Operation(summary = "Reject a price change", description = "A note is required. Never the person who proposed it.")
    public ResponseEntity<ApiResponse<PriceChangeResponse>> rejectPrice(@PathVariable UUID id, @RequestBody(required = false) PriceDecisionRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Price change rejected", pricingService.reject(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @PostMapping("/price-changes/{id}/cancel")
    @PreAuthorize(PRICE_QUEUE)
    @Operation(summary = "Cancel an open price change", description = "The proposer, or an approver.")
    public ResponseEntity<ApiResponse<PriceChangeResponse>> cancelPrice(@PathVariable UUID id, @RequestBody(required = false) PriceDecisionRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Price change cancelled", pricingService.cancel(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }
    // ── Variants ─────────────────────────────────────────────────────────────

    @GetMapping("/items/{id}/variants")
    @PreAuthorize(READ)
    @Operation(summary = "Options and variants of an item")
    public ResponseEntity<ApiResponse<VariantsResponse>> variants(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(variantService.view(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    @PostMapping("/items/{id}/variants")
    @PreAuthorize(WRITE)
    @Operation(summary = "Add variants to an item", description = "Options with their values, and the combinations to create. A variant is an item of its own.")
    public ResponseEntity<ApiResponse<VariantsResponse>> createVariants(@PathVariable UUID id, @RequestBody CreateVariantsRequest request, Authentication auth) {
        var out = variantService.create(TenantContext.getTenantIdAsObject(), id, request, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Variants created", out));
    }

    @PutMapping("/items/{id}/variants/{variantId}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Edit a variant's SKU, barcode, price and cost")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> updateVariant(
            @PathVariable UUID id, @PathVariable UUID variantId, @RequestBody UpdateVariantRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Variant updated", variantService.update(TenantContext.getTenantIdAsObject(), id, variantId, request, caller(auth))));
    }

    // ── Media, documents and packages ────────────────────────────────────────

    @GetMapping("/items/{id}/media")
    @PreAuthorize(READ)
    @Operation(summary = "Pictures and documents of an item")
    public ResponseEntity<ApiResponse<List<MediaResponse>>> media(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(mediaService.list(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping(value = "/items/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @Operation(summary = "Add a picture (JPEG, PNG, WebP) or a PDF document to an item")
    public ResponseEntity<ApiResponse<MediaResponse>> uploadMedia(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String title, @RequestParam(required = false) String altText, Authentication auth) throws IOException {
        var out = mediaService.upload(TenantContext.getTenantIdAsObject(), id, file.getOriginalFilename(), file.getContentType(),
                file.isEmpty() ? null : file.getBytes(), title, altText, caller(auth));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("File added", out));
    }

    @PutMapping("/items/{id}/media/{mediaId}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Change a file's title or description, or make it the main picture")
    public ResponseEntity<ApiResponse<MediaResponse>> updateMedia(@PathVariable UUID id, @PathVariable UUID mediaId,
            @RequestBody MediaUpdateRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("File updated", mediaService.update(TenantContext.getTenantIdAsObject(), id, mediaId, request, caller(auth))));
    }

    @DeleteMapping("/items/{id}/media/{mediaId}")
    @PreAuthorize(WRITE)
    @Operation(summary = "Remove a file from an item")
    public ResponseEntity<ApiResponse<Void>> removeMedia(@PathVariable UUID id, @PathVariable UUID mediaId, Authentication auth) {
        mediaService.remove(TenantContext.getTenantIdAsObject(), id, mediaId, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("File removed", null));
    }

    @GetMapping("/items/{id}/media/{mediaId}/file")
    @PreAuthorize(READ)
    @Operation(summary = "Download a file; add ?thumb=240 for a smaller picture")
    public ResponseEntity<byte[]> mediaFile(@PathVariable UUID id, @PathVariable UUID mediaId,
            @RequestParam(required = false) Integer thumb) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var dl = thumb == null ? mediaService.download(tenantId, id, mediaId) : mediaService.thumbnail(tenantId, id, mediaId, thumb);
        // Always a download plus nosniff: uploaded content is never shown inline in our own origin.
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(dl.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, thumb == null ? "private, no-cache" : "private, max-age=3600")
                .contentType(MediaType.parseMediaType(dl.contentType()))
                .contentLength(dl.sizeBytes())
                .body(dl.bytes());
    }

    @GetMapping("/items/{id}/bundle")
    @PreAuthorize(READ)
    @Operation(summary = "The parts of a package, and what they are worth")
    public ResponseEntity<ApiResponse<BundleResponse>> bundle(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(bundleService.view(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    @PutMapping("/items/{id}/bundle")
    @PreAuthorize(WRITE)
    @Operation(summary = "Set the parts of a package", description = "The list replaces the current parts. Only items of type Package can have parts.")
    public ResponseEntity<ApiResponse<BundleResponse>> setBundle(@PathVariable UUID id, @RequestBody BundleRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Package saved", bundleService.replace(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @GetMapping("/items/{id}/used-in")
    @PreAuthorize(READ)
    @Operation(summary = "The packages that contain this item")
    public ResponseEntity<ApiResponse<List<UsedInResponse>>> usedIn(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(bundleService.usedIn(TenantContext.getTenantIdAsObject(), id)));
    }


    // ── Channels, publishing and the change feed ─────────────────────────────

    @GetMapping("/channels")
    @PreAuthorize(READ)
    @Operation(summary = "Sales channels and how many items are published to each")
    public ResponseEntity<ApiResponse<List<ChannelResponse>>> channels() {
        return ResponseEntity.ok(ApiResponse.success(channelService.channels(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/channels")
    @PreAuthorize(PUBLISH)
    @Operation(summary = "Add a sales channel")
    public ResponseEntity<ApiResponse<ChannelResponse>> createChannel(@RequestBody ChannelRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Channel created", channelService.create(TenantContext.getTenantIdAsObject(), request, caller(auth))));
    }

    @PutMapping("/channels/{id}")
    @PreAuthorize(PUBLISH)
    @Operation(summary = "Change a channel's name, kind, price list or on/off state")
    public ResponseEntity<ApiResponse<ChannelResponse>> updateChannel(@PathVariable UUID id, @RequestBody ChannelRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Channel updated", channelService.update(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @DeleteMapping("/channels/{id}")
    @PreAuthorize(PUBLISH)
    @Operation(summary = "Delete a channel that has nothing published to it")
    public ResponseEntity<ApiResponse<Void>> deleteChannel(@PathVariable UUID id, Authentication auth) {
        channelService.delete(TenantContext.getTenantIdAsObject(), id, caller(auth));
        return ResponseEntity.ok(ApiResponse.success("Channel deleted", null));
    }

    @PostMapping("/channels/{id}/publish")
    @PreAuthorize(PUBLISH)
    @Operation(summary = "Publish items to a channel", description = "Items that pass the channel's rules are published; the others come back with reasons. dryRun checks only.")
    public ResponseEntity<ApiResponse<PublishResponse>> publish(@PathVariable UUID id, @RequestBody PublishRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(channelService.publish(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @PostMapping("/channels/{id}/unpublish")
    @PreAuthorize(PUBLISH)
    @Operation(summary = "Take items off a channel")
    public ResponseEntity<ApiResponse<PublishResponse>> unpublish(@PathVariable UUID id, @RequestBody PublishRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(channelService.unpublish(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    @GetMapping("/channels/{id}/items")
    @PreAuthorize(READ)
    @Operation(summary = "Items published to a channel, whatever their status now")
    public ResponseEntity<ApiResponse<List<ChannelItemResponse>>> channelItems(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "100") int size) {
        return ResponseEntity.ok(ApiResponse.success(channelService.published(TenantContext.getTenantIdAsObject(), id, page, size)));
    }

    @GetMapping("/items/{id}/channels")
    @PreAuthorize(READ)
    @Operation(summary = "Where an item is published, and what stops it elsewhere")
    public ResponseEntity<ApiResponse<List<ItemChannelResponse>>> itemChannels(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(channelService.forItem(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/channels/{code}/feed")
    @PreAuthorize(PUBLISH)
    @Operation(summary = "A channel's catalogue", description = "Active items published to the channel, with variants, priced from the channel's price list. Cost is never included.")
    public ResponseEntity<ApiResponse<FeedResponse>> feed(@PathVariable String code, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "100") int size) {
        return ResponseEntity.ok(ApiResponse.success(channelService.feed(TenantContext.getTenantIdAsObject(), code, page, size)));
    }

    @GetMapping("/sync/changes")
    @PreAuthorize(READ)
    @Operation(summary = "What changed since a cursor", description = "Start with since=0. Keep the returned cursor and send it back; repeat while hasMore is true.")
    public ResponseEntity<ApiResponse<ChangesResponse>> changes(@RequestParam(required = false) Long since, @RequestParam(required = false) Integer limit, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(syncService.changes(TenantContext.getTenantIdAsObject(), since, limit, caller(auth))));
    }


    // ── Reports and suggestions ──────────────────────────────────────────────

    @GetMapping("/reports")
    @PreAuthorize(READ)
    @Operation(summary = "The catalogue reports, and which of them the caller may run")
    public ResponseEntity<ApiResponse<List<ReportDefResponse>>> reports(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(reportService.reports(caller(auth))));
    }

    @GetMapping("/reports/{code}")
    @PreAuthorize(READ)
    @Operation(summary = "Run a report", description = "listId for PRICE_LIST, marginLimit for LOW_MARGIN, days for PRICE_CHANGES and RECENT_CHANGES. Reports with costs need price access.")
    public ResponseEntity<ApiResponse<ReportResponse>> report(@PathVariable String code, @RequestParam(required = false) UUID listId,
            @RequestParam(required = false) Integer marginLimit, @RequestParam(required = false) Integer days, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(reportService.run(TenantContext.getTenantIdAsObject(), code, new CatalogueReportService.Params(listId, marginLimit, days), caller(auth))));
    }

    @GetMapping(value = "/reports/{code}/export", produces = "text/csv")
    @PreAuthorize(EXPORT)
    @Operation(summary = "A report as CSV")
    public ResponseEntity<String> exportReport(@PathVariable String code, @RequestParam(required = false) UUID listId,
            @RequestParam(required = false) Integer marginLimit, @RequestParam(required = false) Integer days, Authentication auth) {
        String body = reportService.csv(TenantContext.getTenantIdAsObject(), code, new CatalogueReportService.Params(listId, marginLimit, days), caller(auth));
        return csv(body, "catalogue-" + code.trim().toLowerCase().replace('_', '-') + ".csv");
    }

    @GetMapping("/enrichment")
    @PreAuthorize(WRITE)
    @Operation(summary = "Items with suggestions for a missing category, brand or SKU",
            description = "Worked out from your own catalogue by fixed rules. Nothing is changed until a suggestion is applied.")
    public ResponseEntity<ApiResponse<EnrichmentResponse>> enrichment(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(enrichmentService.overview(TenantContext.getTenantIdAsObject(), caller(auth))));
    }

    @GetMapping("/items/{id}/enrichment")
    @PreAuthorize(READ)
    @Operation(summary = "Suggestions for one item")
    public ResponseEntity<ApiResponse<EnrichmentResponse.Entry>> itemEnrichment(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(enrichmentService.forItem(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }

    @PostMapping("/items/{id}/enrichment/apply")
    @PreAuthorize(WRITE)
    @Operation(summary = "Apply a suggestion", description = "Fills a category, brand or SKU that is still empty, through the ordinary item edit.")
    public ResponseEntity<ApiResponse<CatalogueItemResponse>> applySuggestion(@PathVariable UUID id, @RequestBody ApplySuggestionRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Suggestion applied", enrichmentService.apply(TenantContext.getTenantIdAsObject(), id, request, caller(auth))));
    }

    // ── Dashboard and Product 360 ────────────────────────────────────────────

    @GetMapping("/dashboard")
    @PreAuthorize(READ)
    @Operation(summary = "Catalogue dashboard", description = "Counts, growth, items per category, recent items and activity. Price queue figures only for price users.")
    public ResponseEntity<ApiResponse<DashboardResponse>> dashboard(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(dashboardService.dashboard(TenantContext.getTenantIdAsObject(), caller(auth))));
    }

    @GetMapping("/items/{id}/overview")
    @PreAuthorize(READ)
    @Operation(summary = "Product 360 overview of one item", description = "The item, its completeness score and what is outstanding.")
    public ResponseEntity<ApiResponse<ItemOverviewResponse>> overview(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(dashboardService.overview(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }
    // ── Import, export and bulk change ───────────────────────────────────────

    @GetMapping(value = "/import/template", produces = "text/csv")
    @PreAuthorize("hasAnyAuthority('CATALOGUE_IMPORT','CATALOGUE_EXPORT','SETTINGS_MANAGE')")
    @Operation(summary = "A CSV file with the columns the import reads, and one example row")
    public ResponseEntity<String> importTemplate() {
        return csv(ImportRules.template(), "catalogue-import-template.csv");
    }

    @PostMapping("/import/preview")
    @PreAuthorize(IMPORT)
    @Operation(summary = "Dry run of an import: what each row would do, nothing is saved")
    public ResponseEntity<ApiResponse<ImportPreviewResponse>> importPreview(@Valid @RequestBody ImportRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(importService.preview(TenantContext.getTenantIdAsObject(), request, caller(auth))));
    }

    @PostMapping("/import")
    @PreAuthorize(IMPORT)
    @Operation(summary = "Apply an import", description = "Refused while rows have problems unless skipErrors is set.")
    public ResponseEntity<ApiResponse<ImportResultResponse>> importApply(@Valid @RequestBody ImportRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(importService.run(TenantContext.getTenantIdAsObject(), request, caller(auth))));
    }

    @GetMapping("/import/jobs")
    @PreAuthorize(IMPORT)
    @Operation(summary = "Recent imports")
    public ResponseEntity<ApiResponse<java.util.List<ImportJobResponse>>> importJobs() {
        return ResponseEntity.ok(ApiResponse.success(importService.jobs(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping(value = "/export", produces = "text/csv")
    @PreAuthorize(EXPORT)
    @Operation(summary = "Export the catalogue as CSV", description = "Cost is included only for users who may see prices.")
    public ResponseEntity<String> export(Authentication auth) {
        return csv(importService.export(TenantContext.getTenantIdAsObject(), caller(auth)), "catalogue.csv");
    }

    @GetMapping(value = "/price-list.pdf", produces = "application/pdf")
    @PreAuthorize(EXPORT)
    @Operation(summary = "The customer price list as a PDF", description = "Active priced items under category headings. vat=incl adds VAT (VAT-registered companies only). Never includes cost.")
    public ResponseEntity<byte[]> priceListPdf(@RequestParam(required = false) UUID listId,
                                               @RequestParam(defaultValue = "excl") String vat,
                                               @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate validUntil) {
        byte[] pdf = priceSheetService.pdf(TenantContext.getTenantIdAsObject(), listId, "incl".equalsIgnoreCase(vat), validUntil);
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"price-list.pdf\"")
                .header("Content-Type", "application/pdf").body(pdf);
    }

    @PostMapping(value = "/labels.pdf", produces = "application/pdf")
    @PreAuthorize(EXPORT)
    @Operation(summary = "Barcode and shelf labels on an A4 sticker sheet", description = "EAN-13, EAN-8 or Code 128 (the SKU when there is no barcode). Never includes cost.")
    public ResponseEntity<byte[]> labelsPdf(@Valid @RequestBody za.co.handyflow.platform.catalogue.dto.LabelRequest request) {
        byte[] pdf = labelService.pdf(TenantContext.getTenantIdAsObject(), request);
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"labels.pdf\"")
                .header("Content-Type", "application/pdf").body(pdf);
    }

    @PostMapping("/items/bulk")
    @PreAuthorize(WRITE)
    @Operation(summary = "Change many items at once (status, category, or prices by a percentage); supports a dry run")
    public ResponseEntity<ApiResponse<BulkResponse>> bulk(@Valid @RequestBody BulkRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(bulkService.run(TenantContext.getTenantIdAsObject(), request, caller(auth))));
    }

    private static ResponseEntity<String> csv(String body, String fileName) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + fileName + "\"")
                .header("Content-Type", "text/csv; charset=UTF-8")
                .body(body);
    }
    // ── Data quality and item approval ───────────────────────────────────────

    @GetMapping("/data-quality")
    @PreAuthorize(READ)
    @Operation(summary = "Data-quality report", description = "Missing basics, odd prices, unfinished drafts and possible duplicates. Cost-based findings only for price users.")
    public ResponseEntity<ApiResponse<DataQualityResponse>> dataQuality(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success(qualityService.report(TenantContext.getTenantIdAsObject(), caller(auth))));
    }

    @PostMapping("/items/{id}/approval")
    @PreAuthorize(WRITE)
    @Operation(summary = "Submit a draft item for approval")
    public ResponseEntity<ApiResponse<ItemApprovalResponse>> submitForApproval(@PathVariable UUID id, @RequestBody(required = false) ApprovalNoteRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Submitted for approval",
                approvalService.submit(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.note(), caller(auth))));
    }

    @GetMapping("/items/{id}/approval")
    @PreAuthorize(READ)
    @Operation(summary = "The latest approval request of an item (empty when there is none)")
    public ResponseEntity<ApiResponse<ItemApprovalResponse>> itemApproval(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(approvalService.latest(TenantContext.getTenantIdAsObject(), id).orElse(null)));
    }

    @GetMapping("/approvals")
    @PreAuthorize(APPROVAL_VIEW)
    @Operation(summary = "Item approval requests by status (default: waiting)")
    public ResponseEntity<ApiResponse<java.util.List<ItemApprovalResponse>>> approvals(@RequestParam(required = false) ItemApprovalStatus status) {
        return ResponseEntity.ok(ApiResponse.success(approvalService.queue(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/approvals/{id}/approve")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Approve a request: the draft becomes active. Not the person who asked.")
    public ResponseEntity<ApiResponse<ItemApprovalResponse>> approveItem(@PathVariable UUID id, @RequestBody(required = false) ApprovalNoteRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Approved",
                approvalService.approve(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.note(), caller(auth))));
    }

    @PostMapping("/approvals/{id}/reject")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Reject a request with a reason: the item stays a draft")
    public ResponseEntity<ApiResponse<ItemApprovalResponse>> rejectItem(@PathVariable UUID id, @RequestBody(required = false) ApprovalNoteRequest request, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Rejected",
                approvalService.reject(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.note(), caller(auth))));
    }

    @PostMapping("/approvals/{id}/withdraw")
    @PreAuthorize(WRITE)
    @Operation(summary = "Take back your own request")
    public ResponseEntity<ApiResponse<ItemApprovalResponse>> withdrawApproval(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Withdrawn", approvalService.withdraw(TenantContext.getTenantIdAsObject(), id, caller(auth))));
    }
}
