# Warehousing code map (generated)

Packages under `platform/.../warehousing/`. One line per class, from its class comment where it has one.


## api (32)

- `WhseAdjustmentApprovalController`
- `WhseBillingController` — Billing invoice generation and settlement. Generating an invoice is the financial commit point of this module (creates the invoice AND posts real GL revenue), so it's ADM
- `WhseBillingDayController`
- `WhseController` — Foundation-layer endpoints — operator profile and client portfolio. FeatureGuard-gated ("warehousing").
- `WhseCycleCountController`
- `WhseDispatchController`
- `WhseDockController`
- `WhseFloorMapController`
- `WhseInboundShipmentController` — The receiving workflow: ASN creation, per-line receipt against a put-away location, and its supporting evidence (delivery notes, ASN documents, ...).
- `WhseInventoryController` — Live stock position reads + manual adjustment. All other mutation happens through the inbound/outbound workflow controllers.
- `WhseItemController` — A client's SKU/item catalogue — list/create nested under the client, id-based ops flat, same convention as CollAgencyDebtorAccountController.
- `WhseLocationController` — The operator's own warehouse location/bin structure — not per-client, see WhseLocation's own Javadoc.
- `WhseLotController`
- `WhseOperationsController`
- `WhseOutboundOrderController` — The fulfilment workflow: order creation, picking/packing/shipping, cancellation, packing-slip PDF, and its supporting evidence (proof of delivery, ...).
- `WhsePackageController` — Tenant staff see their package and usage; only platform administrators assign or change a package.
- `WhsePackingController`
- `WhsePortalAdminController` — Staff-side portal-grant management: invite a client contact, list/revoke their access.
- `WhsePortalAuthController` — /register and /login live under /auth/** — needs adding to SecurityConfig's permitAll() list AND RateLimitFilter's LIMITS array, matching the exact two additions already 
- `WhsePortalDataController`
- `WhseReceivingController`
- `WhseReplenController`
- `WhseReturnsController`
- `WhseScanController`
- `WhseSerialController`
- `WhseSettingsController`
- `WhseSlottingController`
- `WhseStockAlertController` — Stock alerts per warehouse, with warehouse-specific minimum and maximum levels that override the item's defaults.
- `WhseTariffController`
- `WhseTaskController`
- `WhseWarehouseController`
- `WhseWebhookController`

## application/internal (67)

- `WhseAdjustmentApprovalService` — Stock adjustments that need a second person. When the warehouse sets an approval threshold, an adjustment larger than it (in either direction) is asked for by one person 
- `WhseBillableDayRules` — Which calendar days storage is billed. The standard is every day, inclusive (ALL_DAYS): arrival day, dispatch day, weekends and public holidays bill, and a part day bills
- `WhseBillingDayService` — Contract overrides of the billable-day rule, and the holiday list some of them use. Accrual asks #book which days a client's storage bills.
- `WhseBillingService` — The centerpiece of this module — the only thing that posts to the real chart of accounts (mirrors CollAgencyCommissionInvoice's role exactly, see WhseBillingInvoice's own
- `WhseClientService` — Client CRUD — direct structural mirror of CollAgencyClientService, minus the trust-balance escape hatch (WhseClient carries no balance field: the operator holds this clie
- `WhseCycleCountService` — Cycle counts. A session freezes the system quantity of a set of positions; someone counts; every difference is approved by a different person before it posts to the ledge
- `WhseDispatchService` — Dispatch: loading, manifest, proof of delivery. A manifest puts PACKED orders on one vehicle and driver. OPEN (orders can be added and removed) -> LOADING (the truck is b
- `WhseDockRules` — The rules of dock appointments, with no I/O.
- `WhseDockService` — Dock appointments: a carrier booked into a dock door for a slot, to deliver an inbound shipment or collect a dispatch. Two live appointments cannot overlap on the same do
- `WhseDocumentWarehouse` — Chooses the warehouse an inbound shipment or outbound order belongs to. A document is created in the tenant's default warehouse (the database does that); this moves it to
- `WhseEvidenceRules` — What kinds of document can be attached to an inbound receipt, and the checks that go with them.
- `WhseFefo` — First-expiry-first-out planning over the lots that hold available stock. Pure, no I/O.
- `WhseFloorLayout` — Generates a block of racking: a run of aisles, each with bays and levels, laid out on the floor grid with a walking (snake) order for picking. Aisles are rows on the grid
- `WhseFloorMapService` — The floor map: where every location sits in the building and what it holds, plus generating a block of racking in one go and moving a location to another cell. A map cell
- `WhseInboundShipmentService` — The receiving workflow: a client tells the operator stock is coming (createShipment), and staff record each line's actual receipt against a put-away location (receiveLine
- `WhseInventoryService` — Owns every mutation of a WhseInventory stock position AND the WhseStockMovement audit entry that must accompany it, in one place. This is a deliberate design choice not f
- `WhseItemService` — CRUD for a client's SKU/item catalogue, scoped by clientId — see WhseItem's own Javadoc for why this is its own catalogue rather than a dependency on the shared `catalogu
- `WhseLocationService` — CRUD for the operator's own warehouse location/bin structure — not per-client, see WhseLocation's own Javadoc.
- `WhseLotAllocationService` — Allocation and shipping for outbound lines of lot-tracked items. Each line is allocated first-expiry-first-out across lots, each piece is recorded, and shipping posts one
- `WhseLotRules` — Lot and expiry rules. Pure, no I/O. Dates are calendar days in the warehouse's own time zone, supplied by the caller.
- `WhseLotService` — Lots: finding or creating the lot a receipt belongs to, listing them, the expiry report, and switching an item's tracking.
- `WhseNotificationScheduler` — Daily cross-tenant sweep for three proactive Warehousing alerts, same shape/stagger convention as every other reminder scheduler in this codebase — one cross-tenant query
- `WhseNumberGenerator` — Billing invoice numbering — sequence keyed per CLIENT, not just per tenant, same "MODULE_INVOICE:" + clientId shape as CollAgencyNumberGenerator/RecruitmentAgencyService/
- `WhseOperationsService` — Read models for the warehouse operations screens: the dashboard summary, the stock list across all clients, the movement history and what is currently reserved. Read-only
- `WhseOutboundOrderService` — The fulfilment workflow: create -&gt; startPicking (allocates stock) -&gt; markLinePicked (progress tracking) -&gt; markPacked -&gt; markShipped (fulfils the allocation, 
- `WhseOutbox` — The transactional outbox. #record is called in the same transaction as the change it reports, so the event exists exactly when the change does: a rollback takes the event
- `WhsePackageRules` — Package limit rules. Pure: no database, so the wording and the decision are testable on their own.
- `WhsePackageService` — A tenant's Warehousing package, its usage against it, and the checks that refuse new records once a limit is enforced.
- `WhsePackingRules` — The rules of packing, with no I/O.
- `WhsePackingService` — Packing: an order's units are put into numbered packages (box, pallet, ...), each closed with a weighed gross weight and a printable label. Packing is optional. An order 
- `WhsePdfService` — Warehousing document generation. Built on OpenPDF (com.lowagie.text.*), same structure/brand colors/footer technique as every other PDF service in this codebase (e.g. Col
- `WhsePortalAuthService` — Direct mirror of CollAgencyPortalAuthService — shared.PortalUser/ PortalJwtService/PortalUserRepository are genuinely shared, portal- type-agnostic identity infrastructur
- `WhsePortalDataService` — Client-portal-facing read side — direct analog of CollAgencyPortalDataService. A client logged into the portal can see: which clients (of this tenant's operator) they hav
- `WhsePortalService` — Invite/list/revoke of a client's own portal access — direct structural mirror of CollAgencyPortalService (see that class's own Javadoc for why app.frontend.url is used he
- `WhseProfileService` — Direct structural mirror of CollAgencyProfileService — upsert-only, one profile per tenant.
- `WhsePutawayRules` — Where received stock should go. Pure, no I/O. * A destination must be an active storage location (not a dock or staging area), must not hold another client's stock (a 3PL
- `WhsePutawaySyncScheduler` — Creates put-away tasks (and replenishment tasks for pick faces below their minimum) for stock that has landed on a dock or staging location, for every warehousing tenant,
- `WhseReceivingRules` — What is wrong with a line of an inbound shipment. Pure rules, no I/O.
- `WhseReceivingService` — Receiving with inspection. A receipt splits what arrived into good, damaged and held-for-inspection stock, each posted in its own stock status. Held stock is cleared by a
- `WhseReplenRules` — Working out replenishment for one pick face. Pure, no I/O.
- `WhseReplenService` — Replenishment. A rule gives a pick face (a location) a minimum and a maximum for an item. #sync looks at every active rule: where the stock available at the face (less wh
- `WhseReturnsService` — Returns (RMA). A return is expected, received line by line into restocked, held or damaged stock with RETURN movements, and closed. A return linked to a shipped order can
- `WhseSaHolidays` — South African public holidays for a year, worked out from the Public Holidays Act: twelve holidays, two of them tied to Easter, and a holiday that falls on a Sunday is ob
- `WhseScanService` — Turns whatever a scanner (or a keyboard) typed into the thing it names. A scan can match several things, for example the same SKU for two clients, so the answer is a list
- `WhseSerialFlows` — Receiving and returning with serial numbers. The stock movement and the serials are written in one transaction, so a receipt whose serials are wrong (a duplicate, the wro
- `WhseSerialService` — The serial register. An item that is serial tracked carries one serial per unit through receiving, picking, shipping and returns, and every step is written to the serial'
- `WhseSettingsRules` — The warehouse's operating model and industry profile. They are separate on purpose: the model says whose stock is held, the profile says what tracking new items start wit
- `WhseSettingsService` — Reads and changes the operating model and industry profile, and applies them where they matter: new client accounts and new items.
- `WhseSlottingRules` — Slotting: put the items that are picked most in the locations that are nearest the front of the pick walk. Pure, no I/O. Items are classed by pick volume over a period (A
- `WhseSlottingService` — Slotting suggestions from what was actually picked (done pick tasks over a period), and the MOVE tasks that carry them out. A suggestion is only ever a move into an empty
- `WhseSplitPlan` — Splits a quantity of an item that is not lot tracked across the locations that hold it. Pure, no I/O.
- `WhseStockAlertRules` — Stock threshold rules, with no I/O. The minimum and maximum for an item in a warehouse are the warehouse's own values where it has them and the item's defaults otherwise,
- `WhseStockAlertService` — Stock alerts per warehouse. What is wrong is worked out live from the stock (#conditions); #list first brings the saved alerts in line with it, so an alert has a life: ra
- `WhseStorageAccrualScheduler` — Daily accrual for every warehousing tenant. One tenant failing does not stop the others.
- `WhseStorageAccrualService` — Writes one accrual per stocked position per day. Safe to run twice for the same day, and safe for a missed past day because the quantity comes from the movement ledger, n
- `WhseTariffApprovalService` — A second person for storage-tariff and minimum-charge changes. Off by default: a change then applies at once, as before. When a warehouse administrator switches the rule 
- `WhseTariffBook` — The tariff and minimum-charge versions of one warehouse, and the rules for choosing among them. Pure: no database, so the pricing rules can be tested and read in one plac
- `WhseTariffBookSource` — Where the accrual job gets a warehouse's tariff versions from (a seam so the job can be tested without a database).
- `WhseTariffService` — Storage tariffs and minimum charges as effective-dated versions. A change is a new version that starts today or later; a past day can never be re-priced here (corrections
- `WhseTaskService` — The warehouse task engine: pick tasks (one stop on a pick walk, from an order's allocations) and put-away tasks (received stock from a dock or staging location to a stora
- `WhseTierBillingCheck` — Compares a tenant's Warehousing tier with what the platform bills for the module. The platform still bills the flat catalogue price (one price per module, no tiers) until
- `WhseUsagePeriod` — The billing month a usage count belongs to. A tenant's Warehousing subscription renews on a day of the month (its billing anchor); the month runs from that day to the day
- `WhseWarehouseRules` — Codes and names of warehouses. The code is short, upper case and stays the same once chosen.
- `WhseWarehouseService` — The warehouses of a tenant. A location belongs to one of them; the first one (MAIN) is made when the tenant first needs it.
- `WhseWebhookDispatcher` — Delivers the outbox. Every few seconds it claims due deliveries (a short lease, so two servers never send the same one), calls each receiver with a signed POST (5 second 
- `WhseWebhookRules` — What a warehousing webhook must be, how deliveries are signed and retried, and which addresses are never called. Pure, no database or network.
- `WhseWebhookService` — Managing warehousing webhooks and looking at what was sent. The secret is shown once, when a webhook is made or its secret replaced.

## domain/model (17)

- `Gtin` — GTIN-8/12/13/14 (EAN-8, UPC-A, EAN-13, ITF-14) validation using the standard mod-10 check digit.
- `WhseAllocationEvent` — Append-only record of a change to a position's allocated quantity (V600). Allocation reserves stock without changing on-hand, so it is kept apart from WhseStockMovement, 
- `WhseBillingInvoice` — The operator's invoice to a client for storage + handling fees over a billing period — the ONLY thing in this module that posts to the tenant's real chart of accounts (se
- `WhseClient` — A client business whose goods this operator stores and fulfills — direct structural mirror of CollAgencyClient/RecAgencyClient. Rate fields are per-client OVERRIDES of Wh
- `WhseInboundShipment` — An inbound shipment / ASN (advance shipping notice) header — a client telling the operator "this stock is coming." Lines (WhseInboundShipment Line) carry the expected-vs-
- `WhseInboundShipmentLine`
- `WhseInventory` — One client's stock position for one item at one location — the live balance WhseStockMovement's append-only ledger explains the history of. Unique per (tenantId, clientId
- `WhseItem` — One client's SKU/item master — deliberately this module's OWN item catalogue, not a dependency on the shared `catalogue` module: a 3PL client's SKUs belong to their own b
- `WhseItemDetails` — Optional item-master data: barcode, size, weight, cost, stock levels and handling flags. Validated on construction.
- `WhseLocation` — A storage location/bin within THIS OPERATOR's own warehouse — its physical structure, not a per-client concept. Multiple clients' goods can and normally do share the same
- `WhseLocationAccrual` — One day of the fixed pallet/bin fee for one position a client occupies. Figures never change after creation (the database enforces it); the only later change is linking t
- `WhseOutboundOrder` — An outbound fulfillment order — a client asking the operator to pick, pack, and ship stock to an end customer. PENDING -&gt; PICKING -&gt; PACKED -&gt; SHIPPED, with CANC
- `WhseOutboundOrderLine`
- `WhsePortalAccessGrant` — Grants a client's own staff access to a portal view of their inventory and orders with this operator — direct analog of CollAgencyPortalAccessGrant/PayPortalAccessGrant/R
- `WhseProfile` — The 3PL operator's own practice profile — one per tenant, same shell- entity role as CollAgencyProfile/RecAgencyProfile. Carries the operator's default rate card: a clien
- `WhseStockMovement` — Append-only audit trail of every quantity change to a WhseInventory position — same immutability rationale as every other ledger in this engagement (CollAgencyTrustTransa
- `WhseStorageAccrual` — One day of storage for one stock position, with the quantity and the rate frozen on the row. Figures never change after creation (the database enforces this); the only la

## domain/repository (15)

- `WhseAllocationEventRepository`
- `WhseBillingInvoiceRepository`
- `WhseClientRepository`
- `WhseInboundShipmentLineRepository`
- `WhseInboundShipmentRepository`
- `WhseInventoryRepository`
- `WhseItemRepository`
- `WhseLocationAccrualRepository`
- `WhseLocationRepository`
- `WhseOutboundOrderLineRepository`
- `WhseOutboundOrderRepository`
- `WhsePortalAccessGrantRepository`
- `WhseProfileRepository`
- `WhseStockMovementRepository`
- `WhseStorageAccrualRepository`

## dto (43)

- `AddBillingTermsRequest` — Billing terms from a start date. clientId null = the warehouse default. Any value left out carries forward from the terms in force; at least one must be given. minimumSto
- `AddStorageTariffRequest` — clientId null = the warehouse default; itemId needs a clientId. Starts on effectiveFrom, which cannot be in the past.
- `AdjustInventoryRequest` — delta may be negative (e.g. a damage write-off) or positive (a count correction upward) — see WhseInventory.adjustOnHand()'s own Javadoc for the guard against going below
- `AdjustmentThresholdRequest` — Units above which an adjustment needs a second person. Null switches the approval rule off.
- `ApprovalDecisionRequest` — The note a second person leaves when approving or rejecting. Required (5+ characters) only when rejecting.
- `BillingInvoiceResponse`
- `CancelManifestRequest`
- `ChangeStockStatusRequest` — Moves unallocated stock at one location between statuses (AVAILABLE, QUARANTINE, DAMAGED).
- `ClientResponse`
- `CreateClientRequest` — Rate fields may all be left null — the client then falls through to WhseProfile's own defaults.
- `CreateInboundShipmentRequest`
- `CreateItemRequest`
- `CreateManifestRequest` — A dispatch manifest. Vehicle and driver may be added later but are required before loading starts.
- `CreateOutboundOrderRequest`
- `GenerateInvoiceRequest`
- `InboundLineRequest`
- `InboundShipmentLineResponse`
- `InboundShipmentResponse`
- `InventoryResponse`
- `InvitePortalUserRequest`
- `ItemResponse`
- `LocationResponse`
- `ManifestOrderRequest`
- `MarkLinePickedRequest`
- `MarkShippedRequest`
- `OutboundLineRequest`
- `OutboundOrderLineResponse`
- `OutboundOrderResponse`
- `PortalAccessGrantResponse` — Direct mirror of every sibling provider module's own PortalAccessGrantResponse (collectionsagency, recruitmentagency, ...).
- `PortalAuthResponse` — Deliberately a local, per-module DTO (not a shared.PortalAuthResponse — that class does not exist; confirmed via the same real compile-error precedent already established
- `PortalClientSummaryResponse` — Direct mirror of every sibling provider module's own PortalClientSummaryResponse.
- `PortalLoginRequest`
- `PortalRegisterRequest`
- `ProfileResponse`
- `ReceiveLineRequest`
- `RecordDeliveryRequest` — Proof of delivery: who received the goods and when. A signed POD file is attached separately as evidence.
- `RecordInvoicePaymentRequest`
- `RequestAdjustmentRequest`
- `TariffApprovalRuleRequest` — Switches the second-person rule for tariff and minimum-charge changes on or off. A reason is recorded.
- `UpdateClientRequest`
- `UpdateItemRequest` — sku is intentionally not editable here: it is the item's identity. This is a full replace, so send every field you want to keep.
- `UpsertLocationRequest` — Shared shape for create and update — a location has no update-only fields (unlike WhseClient's notes). warehouseId is read on create only (empty = the default warehouse).
- `UpsertProfileRequest`

## . (1)

- `package-info`
