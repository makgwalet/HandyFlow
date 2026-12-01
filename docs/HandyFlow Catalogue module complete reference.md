# HandyFlow Catalogue module: complete reference

Nov 30, 2026 · @Thabang

## Overview

The catalogue is HandyFlow's one list of what a business sells: products, services and packages, with their prices, units, barcodes and pictures. Quotes, invoices, POS and supply chain are meant to read from it instead of keeping their own lists.

**What it owns**

- Items (product, service, package), variants, a category tree, units of measure, attributes.
- SKU, barcodes (one main plus extras), pack sizes, pictures and documents.
- Price lists, price changes with approval and scheduling, minimum price, VAT rate per item.
- Packages (bundles), sales channels and the feed to them.
- CSV import and export, bulk change, data-quality checks, suggestions, 12 reports.
- History of every change, PDFs (price list, labels, product sheet), notifications to approvers.
- Plan limits (Core, Growth, Business, Enterprise).

**What it does not own**

- Stock on hand. POS, Warehousing and Supply Chain keep it.
- Customers, quotes, invoices and payments. Those modules call the catalogue, not the other way round (one exception: the catalogue asks other modules where an item is still used before it lets someone delete it).

**Status on 30 November 2026**

- Chunks CAT-1 to CAT-19 are built. On your machine the whole application compiles (8,217 main and 1,724 test files) and starts, with migrations up to V1015 applied.
- The audit was written against branch `feat/theme-token-phase0` at `2adec70`. `main` (`3361152`) still has the old 13-file catalogue, so none of this is merged.
- The new work sits uncommitted on top of remote head `887ca73`, by your instruction.
- Backend tests that need Spring or Postgres have never run. See Testing and verification status.

## Architecture

&#91;embedded content: catalogue layers · web, API, services and rules, database, facade\]

The catalogue is a Spring Modulith module. Its `package-info` allows dependencies on `shared`, `notifications`, `identity` and `admin` only. Rules are plain classes with no Spring, so they can be tested alone. Services are optional-injected where a feature is off by default (`@Autowired(required = false)`), which keeps constructors and tests unchanged. Documents share one stack: `DocumentRenderer.pdf`, Thymeleaf templates in `resources/documents/`, `DocumentBranding`, ZXing barcodes and OpenHTMLtoPDF.

## Data model

The catalogue uses 18 tables, all with `tenant_id`, in migrations V6 to V1015. Every query filters by tenant. Deleted rows are kept with `deleted_at` (soft delete) and the unique rules only apply to live rows.

| Table | Holds | Key rules |
| --- | --- | --- |
| `catalogue_items` | Items, services, packages and variants (a variant is an item with `parent_id`) | Name, SKU and barcode unique per tenant among live rows, case-insensitive. Cost and minimum price cannot be negative. Money is NUMERIC(15,2). |
| `catalogue_categories` | Category tree (`parent_id`, max depth 5) | Name unique among siblings |
| `catalogue_units` | Units of measure: code, name, kind, decimals (0 to 4) | Code unique per tenant |
| `catalogue_attribute_definitions` | Extra fields per category (text, number, list and so on) | Code unique per tenant |
| `catalogue_item_attribute_values` | The value of an attribute on an item | One value per item and attribute |
| `catalogue_price_lists` | Retail (default) and other lists | Exactly one default per tenant; code unique |
| `catalogue_price_changes` | Proposed, scheduled and applied price changes, with who and when | One open change per item and list. Status PENDING, SCHEDULED, APPLIED, REJECTED, CANCELLED |
| `catalogue_settings` | Per-tenant switches: price approval, item approval | One row per tenant |
| `catalogue_variant_options` | Option names and values of a parent (size, colour) | Up to 3 options |
| `catalogue_item_approvals` | Requests to put a draft item live | One open request per item. The approver cannot be the requester (database check) |
| `catalogue_item_media` | Picture and document records; the bytes are in file storage | Only one main picture per item, and it must be an image |
| `catalogue_bundle_components` | Parts of a package, with quantities | Quantity above 0; an item cannot contain itself |
| `catalogue_channels` | Sales channels: POS, WEB, MARKETPLACE, PRINT, OTHER | Code like `web-shop`, unique per tenant |
| `catalogue_item_channels` | Which item is published to which channel |  |
| `catalogue_audit_events` | History of every change, with a number (`seq`) that orders the change feed | Never updated |
| `catalogue_import_jobs` | Result of each CSV import | Mode CREATE\_ONLY, UPDATE\_ONLY or CREATE\_OR\_UPDATE |
| `catalogue_item_barcodes` | Extra barcodes (case, inner pack, supplier) | Index on the code is not unique, by design |
| `catalogue_item_packs` | Pack sizes: name, quantity, optional price | Quantity above 0; name unique per item |

One more table belongs to invoicing but points at the catalogue: `inv_customer_price_list` (V1001) records which price list a customer buys on.

**Item fields**

- Identity: `name` (255), `description`, `sku` (50), `barcode` (100), `brand` (100).
- Type: PRODUCT, SERVICE, LABOUR, SUBSCRIPTION, PACKAGE, RENTAL, CONSUMABLE, OTHER.
- Status: DRAFT, ACTIVE, SUSPENDED, DISCONTINUED, ARCHIVED, with a reason and a change time.
- Money: `default_price`, `cost_price`, `min_price`, `vat_rate`, `vat_exempt`.
- Variants: `parent_id`, `variant_key` (for example `size=large|colour=red`), `variant_label`, `variant_values`.
- `sku` and `barcode` were added by the POS stock migration V41, and `vat_exempt` by V55. The POS module therefore shares this table.

**Migrations that belong to the catalogue**

| Version | Adds |
| --- | --- |
| V6, V27 | Original items and categories; module registration |
| V476 | Type, status, brand, cost; live-row unique indexes; audit table; first permissions |
| V477 | The full permission set |
| V478 | Units, category tree, attributes |
| V479 | Minimum price, price lists, price changes, settings |
| V480 | Variants |
| V481 | Import jobs |
| V482 | Item approval |
| V483 | Media and package parts |
| V484 | Channels and the change-feed number |
| V1001 | Customer price list (invoicing) |
| V1012 | Trigram search indexes on name, SKU and brand (skipped with a notice if `pg_trgm` is unavailable) |
| V1013 | Extra barcodes |
| V1014 | Pack sizes |
| V1015 | The four Catalogue tiers in the tier book |

Flyway on your machine runs with `outOfOrder` active, so a migration with a lower number than the latest applied one still runs.

## Backend services

There are 24 services in `application/internal`. Each does one job and calls a pure rules class (in `domain/model`) for every decision, so the rules can be tested without Spring or a database. Controllers only check permission, build a `Caller` and call a service.

| Service | Does | Rules class |
| --- | --- | --- |
| `CatalogueService` | Items: list, create, edit, status changes, delete and restore, history, categories, tax class | `CatalogueRules`, `LifecycleRules`, `RestoreRules`, `TaxClassRules`, `SearchRules`, `NewPriceRules` |
| `CatalogueStructureService` | Units, attribute definitions and values, standard units at sign-up | `StructureRules` |
| `CataloguePricingService` | Price lists, price changes with maker-checker approval, scheduled prices, minimum price, settings, the prices other modules read | `PricingRules` |
| `CataloguePriceScheduler` | Nightly job that applies due price changes |  |
| `CatalogueVariantService` | Options and variants (up to 3 options, 200 variants per parent) | `VariantRules` |
| `CatalogueBarcodeService` | Extra barcodes, in-store EAN-13 generation | `BarcodeRules` |
| `CataloguePackService` | Pack sizes (up to 5 per item) | `PackRules` |
| `CatalogueBundleService` | Package parts and what a package is worth | `BundleRules` |
| `CatalogueMediaService` | Pictures and documents, downloads, thumbnails | `MediaRules`, `ThumbnailRules` |
| `CatalogueApprovalService` | Item approval: submit, approve, reject, withdraw | `CatalogueRules` |
| `CatalogueBulkService` | Change many items at once, with a dry run | `BulkRules` |
| `CatalogueImportService` | CSV import (dry run and apply), export, import history | `ImportRules` |
| `CatalogueChannelService` | Channels, publishing, the channel feed | `ChannelRules` |
| `CatalogueSyncService` | Change feed by cursor |  |
| `CatalogueDashboardService` | Dashboard and the Product 360 overview | `DashboardRules`, `CompletenessRules` |
| `CatalogueQualityService` | Data-quality report | `DataQualityRules` |
| `CatalogueEnrichmentService` | Suggestions for missing category, brand or SKU | `EnrichmentRules` |
| `CatalogueReportService` | 12 reports and their CSV export | `ReportRules` |
| `CataloguePriceSheetService` | Customer price list PDF | `PriceSheetRules` |
| `CatalogueLabelService` | Barcode and shelf labels PDF | `LabelRules` |
| `CatalogueProductSheetService` | Product sheet PDF | `ProductSheetRules` |
| `CatalogueNotifier` | In-app notifications to approvers and writers | `CatalogueNotificationRules` |
| `CatalogueEntitlements` | Plan limits and feature checks | `EntitlementRules` |
| `CatalogueTenantEvents` | Sets up units and the Retail list when a tenant is created |  |
| `CatalogueFacadeImpl` | What other modules may read (see Integration) |  |

**Patterns used everywhere**

- **Caller.** A small record with the user id and what they may do (see prices, write prices, archive, approve prices). Services use it to hide cost and margin.
- **Optional wiring.** Newer collaborators are fields marked `@Autowired(required = false)` so that existing constructors and tests did not change. A missing one switches that check off.
- **Audit.** Every change writes a `catalogue_audit_events` row through `CatalogueAuditEvent.of(...)`. An entity type of ITEM also publishes a `CatalogueItemChanged` event.
- **Errors.** `IllegalArgumentException` for a bad request (shown to the user), `ConflictException` for a clash, `ResourceNotFoundException`, `AccessDeniedException` for permission, HTTP 402 for plan limits.
- **Limits live in the rules classes**, for example 2,000 rows per import, 200 items per bulk call, 12 pictures and 10 documents per item, 5 MB per picture and 10 MB per document.

## API reference

The module has 88 endpoints under `/api/v1/catalogue`, all in `CatalogueController`. Responses use the standard `ApiResponse` wrapper. The Permission column uses the names defined in the Permissions section (PICK, READ, WRITE and so on).

### Items

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET `/items` | PICK | Sellable items for pickers (quotes, invoices, POS), up to 200 |
| GET `/items/search` | READ | Paged list with search, filters and sorting |
| GET `/items/{id}` | READ | One item |
| GET `/items/{id}/overview` | READ | Product 360 overview |
| GET `/items/{id}/history` | READ | Change history |
| POST `/items` | WRITE | Create an item |
| PUT `/items/{id}` | WRITE | Edit an item |
| POST `/items/{id}/status` | WRITE | Move through the lifecycle |
| DELETE `/items/{id}` | ARCHIVE | Delete (soft); refused while the item is in a package, on a channel, on an open quote or on a running schedule |
| GET `/items/deleted` | ARCHIVE | Deleted items, newest first, up to 200 |
| POST `/items/{id}/restore` | ARCHIVE | Bring a deleted item back as a draft |
| POST `/items/bulk` | WRITE | Change up to 200 items at once, with a dry run |
| GET `/items/{id}/sheet.pdf` | READ | Product sheet PDF (`?vat=incl` for prices with VAT) |

### Structure

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET, POST `/categories`; PUT, DELETE `/categories/{id}` | PICK for list, WRITE for create and edit, ARCHIVE for delete | Category tree. Only an empty category can be deleted. |
| GET `/units` | PICK | Units of measure (standard set is created on first use) |
| POST `/units`; PUT, DELETE `/units/{id}` | ADMIN | Manage units; an unused unit only can be deleted |
| GET `/attributes` | READ | Attribute definitions |
| POST `/attributes`; PUT, DELETE `/attributes/{id}` | ADMIN | Manage attributes; one with values cannot be deleted |
| GET `/settings`, PUT `/settings` | READ, ADMIN | Price approval and item approval switches |

### Pricing

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET `/price-lists` | READ | Price lists |
| POST `/price-lists`; PUT, DELETE `/price-lists/{id}` | ADMIN | Manage lists; one with price history cannot be deleted |
| GET `/items/{id}/pricing` | PRICE\_QUEUE | Prices on every list, cost and margin (cost hidden without the price-read permission) |
| GET, POST `/items/{id}/price-changes` | PRICE\_QUEUE, PRICE\_WRITE | History; propose a change |
| PUT `/items/{id}/min-price` | PRICE\_WRITE | Set or clear the minimum price |
| GET `/price-changes` | PRICE\_QUEUE | Queue by status |
| POST `/price-changes/{id}/approve`, `/reject` | PRICE\_DECIDE | Decide a change |
| POST `/price-changes/{id}/cancel` | PRICE\_QUEUE | Cancel an open change |
| GET `/price-list.pdf` | EXPORT | Customer price list PDF (`listId`, `vat`, `validUntil`) |

### Variants, barcodes, packs, packages, pictures

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET, POST `/items/{id}/variants`; PUT `/items/{id}/variants/{variantId}` | READ, WRITE | Options and variants |
| GET, POST `/items/{id}/barcodes`; DELETE `/items/{id}/barcodes/{barcodeId}` | READ, WRITE | Extra barcodes; `generate=true` makes an in-store code |
| GET, POST `/items/{id}/packs`; DELETE `/items/{id}/packs/{packId}` | READ, WRITE | Pack sizes |
| GET, PUT `/items/{id}/bundle`; GET `/items/{id}/used-in` | READ, WRITE | Package parts; which packages contain an item |
| GET, POST `/items/{id}/media`; PUT, DELETE `/items/{id}/media/{mediaId}` | READ, WRITE | Pictures (JPEG, PNG, WebP) and PDF documents |
| GET `/items/{id}/media/{mediaId}/file` | READ | Download; `?thumb=192` for a small picture |

### Approvals

| Method and path | Permission | Purpose |
| --- | --- | --- |
| POST, GET `/items/{id}/approval` | WRITE, READ | Submit a draft for approval; latest request |
| GET `/approvals` | APPROVAL\_VIEW | Queue (default: waiting) |
| POST `/approvals/{id}/approve`, `/reject` | APPROVE | Decide; not the person who asked |
| POST `/approvals/{id}/withdraw` | WRITE | Take back your own request |

### Import, export, documents, labels

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET `/import/template` | Import, export or settings | CSV template |
| POST `/import/preview` | IMPORT | Dry run |
| POST `/import` | IMPORT | Apply |
| GET `/import/jobs` | IMPORT | Recent imports |
| GET `/export` | EXPORT | Whole catalogue as CSV (recorded in the history) |
| POST `/labels.pdf` | EXPORT | Barcode and shelf labels on A4 sticker sheets |

### Channels and feed

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET `/channels` | READ | Channels with published counts |
| POST `/channels`; PUT, DELETE `/channels/{id}` | PUBLISH | Manage channels; delete only when empty |
| POST `/channels/{id}/publish`, `/unpublish` | PUBLISH | Up to 200 items per call |
| GET `/channels/{id}/items`, GET `/items/{id}/channels` | READ | What is published where |
| GET `/channels/{code}/feed` | PUBLISH | A channel's catalogue, paged |
| GET `/sync/changes` | READ | Changes since a cursor |

### Insight

| Method and path | Permission | Purpose |
| --- | --- | --- |
| GET `/dashboard` | READ | Counts, growth, top categories |
| GET `/data-quality` | READ | Records that need attention |
| GET `/enrichment`, GET `/items/{id}/enrichment` | WRITE, READ | Suggestions |
| POST `/items/{id}/enrichment/apply` | WRITE | Apply a suggestion |
| GET `/reports`, GET `/reports/{code}` | READ | The 12 reports |
| GET `/reports/{code}/export` | EXPORT | A report as CSV |
| GET `/plan` | READ | Plan, item count against the cap, included features |

## Permissions

The catalogue has 11 permissions, created in V476 and V477. `SETTINGS_MANAGE` also works as a baseline for most actions, so existing roles kept their access.

| Permission | Lets a person |
| --- | --- |
| `CATALOGUE_READ` | View items, history, reports (read-only permission) |
| `CATALOGUE_WRITE` | Create and edit items, variants, barcodes, packs, pictures, packages; bulk change |
| `CATALOGUE_ARCHIVE` | Delete and restore items, delete categories |
| `CATALOGUE_IMPORT` | Import files |
| `CATALOGUE_EXPORT` | Export the catalogue and reports, print price lists and labels |
| `CATALOGUE_PUBLISH` | Manage channels, publish items, read channel feeds |
| `CATALOGUE_ADMIN` | Units, attributes, price lists, and the approval switches |
| `CATALOGUE_APPROVE` | Approve or reject new items going live |
| `CATALOGUE_PRICE_READ` | See cost price, margin and the price queue |
| `CATALOGUE_PRICE_WRITE` | Propose price changes, set minimum price, set a cost price |
| `CATALOGUE_PRICE_APPROVE` | Approve or reject price changes |

**Who gets what by default**

- Roles with `SETTINGS_MANAGE` received read, write, archive, import, export and publish.
- The `ADMIN` role received `CATALOGUE_ADMIN`.
- Nobody received the price permissions or either approve permission automatically. The owner decided that managing settings must stay separate from seeing cost or approving commercial changes. Grant them by hand to a role.

**Endpoint groups**

| Name | Allowed authorities |
| --- | --- |
| PICK | Invoicing and POS users, catalogue read or write, settings, and any catalogue role |
| READ | Catalogue read or write, settings, invoice create, POS read or manage, and any catalogue role |
| WRITE | `CATALOGUE_WRITE`, `SETTINGS_MANAGE` |
| ARCHIVE | `CATALOGUE_ARCHIVE`, `SETTINGS_MANAGE` |
| IMPORT, EXPORT, PUBLISH | The matching permission, or `SETTINGS_MANAGE` |
| ADMIN | `CATALOGUE_ADMIN` only |
| APPROVE | `CATALOGUE_APPROVE` only |
| APPROVAL\_VIEW | Approve, write or settings |
| PRICE\_WRITE | `CATALOGUE_PRICE_WRITE` only |
| PRICE\_DECIDE | `CATALOGUE_PRICE_APPROVE` only |
| PRICE\_QUEUE | Price approve, price read or price write |

"Any catalogue role" means the eight specialist permissions in `CataloguePermissions.ANY_CATALOGUE_ROLE`. Anyone holding one can open the catalogue and read items, so an approver can see the item they approve and an exporter can open reports.

**Cost and margin.** They are never in a response unless the caller holds `CATALOGUE_PRICE_READ`. This applies to the item, the pricing screen, the history (cost lines are blanked), exports and every PDF. The price-list, label and product-sheet builders do not take cost as an input at all.

**Sidebar and API agree.** The web sidebar (`CATALOGUE_SECTIONS`) shows a section only to roles that the API lets in. A test (`CataloguePermissionParityTest`) keeps the two lists together.

| Sidebar section | Shown to |
| --- | --- |
| Dashboard, Products and services, Categories | Everyone with catalogue access |
| Item approvals | Approve, write, settings |
| Price lists | Price read, write, approve, or admin |
| Price approvals | Price read, write, approve |
| Channels | Publish, admin, settings |
| Data quality | Write, approve, admin, settings |
| Suggestions | Write, settings |
| Reports | Write, export, price read, admin, settings |
| Import and export | Settings, import, export |
| Units of measure, Attributes | Admin |

**Rules about people**

- The person who asked for an item or price to go live cannot approve it. This is checked in code and, for items, by a database constraint.
- Cost and the minimum price may only be set by someone who can write prices. A new item's selling price is held for approval when price approval is on and the creator cannot write prices.

## Business rules

These are the rules the code enforces today. Each lives in a pure rules class, so a change to a rule is a change to one file and its test.

### Item lifecycle

| From | Can move to |
| --- | --- |
| DRAFT | ACTIVE, ARCHIVED |
| ACTIVE | SUSPENDED, DISCONTINUED, ARCHIVED |
| SUSPENDED | ACTIVE, DISCONTINUED, ARCHIVED |
| DISCONTINUED | ACTIVE, ARCHIVED |
| ARCHIVED | DRAFT |

- Only ACTIVE items can be picked for new quotes, invoices and sales. Old documents keep reading items in any status.
- Moving to SUSPENDED, DISCONTINUED or ARCHIVED needs a written reason. DISCONTINUED and ARCHIVED also need the archive permission.
- When a main item goes down, its variants go with it. When it comes back to ACTIVE, variants that went down with it come back too. A variant someone set to another status is left alone.
- A new item starts as a draft or active. If item approval is on and the creator cannot approve, it starts as a draft and must be submitted for approval.

### Identity and barcodes

- Name (255), SKU (50), brand (100) and barcode (100) are trimmed. Name, SKU and barcode must be unique among live items of the tenant, ignoring case. A deleted item does not block a code.
- Extra barcodes: up to 10 per item, 40 characters, each with a note (60). Codes of 8, 12, 13 or 14 digits must pass the GS1 check digit. A code already used by another item, as main or extra barcode, is refused.
- "Make an in-store code" creates an EAN-13 starting with 2, which is reserved for in-store use.
- Scanning at the till finds an item by its main barcode or any extra barcode, among sellable items.

### Prices, approval and scheduling

- The Retail list is the default and reads the item's own price. Other lists read the latest applied price change for that list. Money has two decimals.
- A price change has a date (today, or up to two years ahead; never in the past), an optional reason and a status: PENDING, SCHEDULED, APPLIED, REJECTED or CANCELLED. Only one change can be open per item and list.
- **Price approval switch** (`CATALOGUE_ADMIN` sets it). When on, a change needs another person with `CATALOGUE_PRICE_APPROVE`. The proposer can never decide their own change, in code and by the data. The price field on the item form is locked and the person is told to use Change price. A new item's price is held, and the item stays a draft, if the creator cannot write prices.
- **Minimum price.** No price on any list may go below it. It is checked when proposing and again when applying.
- **Scheduled changes** are applied each night by `CataloguePriceScheduler`. If the item's price was edited after the change was scheduled, the job cancels the change with a reason ("Not applied: the price changed from R100.00 to R110.00 after this was scheduled. Propose it again."), so a later edit is never undone silently. Each change is applied in its own transaction, so one failure does not hold back the others.
- The audit line for a change reads like "Retail: R 100.00 to R 120.00 from 1 Dec 2026".

### Tax classes

- An item is Standard, Zero-rated or Exempt. The stored columns stay `vat_rate` and `vat_exempt`; the class is read from them.
- Standard uses the company's current standard rate, so a rate change needs no item edits. Zero-rated is 0% on a VAT-registered supply. Exempt has no VAT.
- Any other percentage is refused for a new item. An old item that already carries another rate may keep it.
- A company that is not VAT registered is handled when a document is made, not on the item. The price list PDF prints prices with VAT only if the tenant has a VAT number.

### Item approval (going live)

- With item approval on, a draft is submitted with a note, and a person with `CATALOGUE_APPROVE` approves it (it becomes ACTIVE) or rejects it with a reason (it stays a draft). The requester can withdraw. One open request per item. Nobody can approve their own request.

### Variants

- Up to 3 options (Size, Colour), up to 20 values each, at most 100 variants per request and 200 per main item.
- Each combination gets a key such as `size=large|colour=red`, unique per parent. Name and SKU are generated from the parent and can be edited.
- A variant cannot have variants, and an archived item cannot get any. The main item is judged by its variants for pricing and publishing.
- Editing a main item's name, description, brand, type, unit, category or tax class passes down to its variants. A variant keeps its own price, cost, SKU and barcode.

### Packages and pack sizes

- A package is an item of type PACKAGE with up to 30 parts, each with a quantity above 0 and up to 9999.999. A package cannot contain itself, another package, or an item that has variants (choose a variant instead). The service reports what the parts are worth against the package price.
- A pack size ("Box of 12") is a name, a quantity of the item's own unit and an optional price. Up to 5 per item; names are unique per item. Setting a pack price needs the price permission. No other module uses pack sizes yet, except through `CatalogueFacade.packsOf`.

### Pictures and documents

- Pictures: JPEG, PNG or WebP up to 5 MB, up to 12 per item. Documents: PDF up to 10 MB, up to 10 per item. The type is checked from the file's first bytes, not the name.
- One main picture per item. Files are always sent as downloads with `nosniff`, never shown inline from our own origin.
- `?thumb=` returns a smaller PNG or JPEG (32 to 800 pixels, default 240). Pictures over 40 million pixels are sent as they are.

### Delete and restore

- **Delete** is soft. It is refused while the item (or any of its variants) is part of a package, published on a channel, on an open quote (draft or sent) or on an active or paused recurring schedule. The message names what uses it and suggests archiving.
- **Restore** brings an item back as a DRAFT with the reason "Restored". Variants deleted at the same moment (within a minute) come back with it. A restore is refused if its name, SKU or barcode is now used by a live item. A variant of a deleted item cannot be restored alone; restore the main item.
- A category can be deleted only when empty.

### Import, export and bulk change

- **CSV import.** Columns: sku, name, description, category, unit, brand, barcode, type, status, price, cost, vat\_rate, vat\_exempt. Common header names are understood (code, item code, product name and so on). A file needs a `sku` or `name` column.
- Modes: CREATE\_ONLY, UPDATE\_ONLY, CREATE\_OR\_UPDATE. Rows match on SKU. A dry run (`/import/preview`) shows what each row would do and saves nothing. Limits: 2,000 rows and 2 million characters. Cells that start like formulas are neutralised.
- An export is written to the history, with who exported. Cost is included only for people who may see prices.
- **Bulk change** takes up to 200 items and changes status, category or prices by a percentage from -90% to +500% (rounded to the cent). It supports a dry run. Price changes go through the approval rules.

### Channels and the change feed

- Channel kinds: POS, WEB, MARKETPLACE, PRINT, OTHER. At most 20 per tenant; delete only when empty.
- To publish, an item must be ACTIVE and have a price on the channel's list. Web and marketplace channels also need a description, a picture and a SKU. POS needs a SKU or a barcode. A variant is never published alone; it goes with its main item. Up to 200 items per call.
- The feed is paged (200 default, 500 maximum). `/sync/changes?since=` returns changes after a cursor.
- Known weakness: the cursor number is given when a change is saved, not when it is committed, so a long transaction can commit below a cursor a consumer has passed. A reliable outbox is on the roadmap.

### Data quality, suggestions and reports

- Data-quality findings include: possible duplicates (names at least 94% alike), active with no price, price below cost, price below the minimum, no category, no SKU, goods with no barcode, no description and drafts older than 30 days. Cost-based findings show only to price readers.
- Suggestions fill a missing category, brand or SKU from the tenant's own catalogue. There is no machine learning and nothing leaves the system.
- The 12 reports: Price list, Margins, Low margins, Items without a cost, Price changes, Packages and savings, Items by category, Items by status, Recently changed items, Items without a picture, Goods without a barcode, Active items not on any channel. Five need the price permission (Margins, Low margins, Items without a cost, Price changes, Packages and savings). Reports are capped at 5,000 rows.

## Documents, notifications and audit trail

### PDFs

All three use the shared document stack: Thymeleaf templates in `resources/documents/`, `DocumentRenderer.pdf(template, model)` (jsoup and OpenHTMLtoPDF), the tenant's name, colour and logo through `DocumentBranding`, and `DocumentFormat` for money and dates. No iText.

| Document | Endpoint | Template | Notes |
| --- | --- | --- | --- |
| Customer price list | `GET /price-list.pdf` | `price-list.html` | One price list, grouped by category, optional "valid until" date. With VAT only if the tenant has a VAT number. Cost is not an input. |
| Labels | `POST /labels.pdf` | `labels.html` | Barcode (ZXing) and shelf labels on A4 sticker sheets: L7160, L7159, L7163, L7651 or a plain 3 by 8 grid. Start part-way down a used sheet. Limits: 500 items, 100 copies, 1,000 labels. EAN-13, EAN-8 and Code 128; a bad check digit is refused. |
| Product sheet | `GET /items/{id}/sheet.pdf` | `product-sheet.html` | Picture (PNG or JPEG up to 3 MB), description, attributes, price with or without VAT. |

All three need the export permission (the product sheet needs read) and the Documents feature of the plan.

### Notifications

Six types, all in-app and email, sent by `CatalogueNotifier`. Failures are logged and never block the action.

| Type | When | To |
| --- | --- | --- |
| `CATALOGUE_PRICE_PENDING` | A price change is proposed | Holders of `CATALOGUE_PRICE_APPROVE`, not the proposer. Company admins if nobody holds it. Up to 25 people. |
| `CATALOGUE_PRICE_DECIDED` | Approved, rejected or cancelled | The proposer |
| `CATALOGUE_ITEM_PENDING` | An item is submitted for approval | Holders of `CATALOGUE_APPROVE`, not the requester |
| `CATALOGUE_ITEM_DECIDED` | Item approved or rejected | The requester |
| `CATALOGUE_PRICES_APPLIED` | Nightly digest of scheduled prices that took effect (first 10 lines) | Holders of `CATALOGUE_PRICE_WRITE`, or company admins |
| `CATALOGUE_IMPORT_DONE` | An import left rows out or failed | The person who ran it |

An item alert never repeats prices. Emails use the shared layout, which still has a text-only header with no tenant logo (an audit finding that applies to every module).

### Audit trail

Every change writes a `catalogue_audit_events` row with entity type, id and name, action, a short detail, and the actor. The history screen shows the actor's name. 25 actions are recorded:

CREATED, UPDATED, PRICE\_CHANGED, STATUS\_CHANGED, DELETED, RESTORED, PRICE\_PROPOSED, PRICE\_APPROVED, PRICE\_REJECTED, PRICE\_CANCELLED, SETTING\_CHANGED, APPROVAL\_REQUESTED, ITEM\_APPROVED, ITEM\_REJECTED, APPROVAL\_WITHDRAWN, MEDIA\_ADDED, MEDIA\_CHANGED, MEDIA\_REMOVED, BUNDLE\_CHANGED, BARCODE\_CHANGED, PACKS\_CHANGED, PUBLISHED, UNPUBLISHED, CHANNEL\_CHANGED, EXPORTED.

- People without the price-read permission see history lines with cost, minimum price and other lists' prices left out.
- Each audit row also carries a sequence number. The change feed reads the table in that order.
- A change to an item publishes a `CatalogueItemChanged` event before the transaction commits. Nothing listens to it yet.

## Plans and entitlements

Plan limits exist but are **off by default**: nothing is checked and no tenant is limited until an administrator turns them on. A tenant with no Catalogue tier assigned is unlimited in every mode.

### Tiers

|  | Core | Growth | Business | Enterprise |
| --- | --- | --- | --- | --- |
| Items and variants (not deleted, not archived) | 500 | 5,000 | 25,000 | unlimited |
| Price lists (including Retail) | 1 | 3 | unlimited | unlimited |
| Channels | none | none | 2 | unlimited |
| Variants, packages, bulk change | no | yes | yes | yes |
| PDFs (price list, labels, product sheet) | no | yes | yes | yes |

Core is for sole traders and service firms, Growth for shops and trades, Business for multi-branch retail and e-commerce, Enterprise for groups. The proposed prices (R0, R199, R549 and from R2,500 a month) are a starting point from the audit and are not validated. No prices are seeded in the tier book.

Never limited by tier: tenant isolation, history, export of your own data, VAT correctness, reading.

### Mode

Set `handyflow.catalogue.entitlements`:

| Value | Effect |
| --- | --- |
| `off` (default) | Nothing is checked |
| `report` | A breach is logged as `CATALOGUE-ENTITLEMENT-REPORT` and the action goes ahead. Run this first to see who would be affected. |
| `enforce` | The request is refused with HTTP 402 and a plain message |

### Where the checks sit

- New item (also for each row of an import): the item cap.
- New variants: the Variants feature and the item cap for the number being added.
- Package parts: Packages. Bulk change: Bulk change.
- New price list: the price-list cap. New channel: the channel cap and the Channels feature.
- Price list, labels and product sheet PDFs: Documents.

### How a tenant gets a tier

An administrator assigns the tier through the existing admin tier assignment, using module key `catalogue` and tier code CORE, GROWTH, BUSINESS or ENTERPRISE. V1015 adds those four rows to `module_tiers`. `ModuleTierFacade.currentTier(tenantId, moduleKey)` in the admin module reads the tenant's current row; the catalogue never touches the tier tables. `GET /plan` shows a tenant its tier, how many items it has against the cap and what the plan includes. No screen uses `/plan` yet.

An import that reaches the cap stops partway; rows before it are saved.

## Frontend

The screens live in `handyflow-web/src/pages/catalogue` (React 19, Vite, TypeScript, React Query). `CataloguePage` loads each section lazily. The sidebar comes from `CATALOGUE_SECTIONS` in `navigation/moduleSections.ts`. All screens use the design tokens and a shared accessible dialog (focus trap, Escape, focus returns).

### Screens

| Section | File | What it does |
| --- | --- | --- |
| Dashboard | `CatalogueDashboard` | Counts by status, growth by month, top categories, incomplete records, pending approvals |
| Products and services | `ItemsPanel` | Search, filters, paging, create and edit, status change, delete. Selection bar: Change selected (bulk), Print labels. Buttons: Deleted items (restore), import and export links |
| Product 360 | `Product360` | One item with tabs: Overview, Attributes, Media, Barcodes, Pack sizes, Package (packages only), Variants and Channels (main items only), Pricing (price readers only), History. Header buttons: Product sheet (PDF) and With VAT |
| Categories | `CategoriesPanel` | Category tree |
| Item approvals | `ItemApprovalsPanel` | Queue, approve, reject |
| Price lists | `PriceListsPanel` | Lists and their settings |
| Price approvals | `PriceApprovalsPanel` | Pending and scheduled changes |
| Channels | `ChannelsPanel` | Channels, publishing, what blocks an item |
| Data quality | `DataQualityPanel` | Findings with links to the items |
| Suggestions | `SuggestionsPanel` | Apply a suggested category, brand or SKU |
| Reports | `ReportsPanel` | The 12 reports and CSV download |
| Import and export | `ImportPanel` | Template, dry run, import, history, export, price list PDF card |
| Units of measure, Attributes | `UnitsPanel`, `AttributesPanel` | Setup (admin) |

Modals and tabs: `PricingModal`, `VariantsModal`, `BulkModal`, `LabelsModal`, `DeletedItemsModal`, `MediaTab`, `BarcodesTab`, `PacksTab`, `PackageTab`, `ChannelsTab`.

### The logic file

`catalogue.logic.ts` (about 860 lines) holds everything that is not drawing: types, label text, money and date formatting, request builders and the checks the screen runs before it calls the server (`mediaProblem`, `barcodeProblem`, `packProblem`, `labelProblem`, `savingText` and so on), plus `thumbUrl`, `priceSheetParams`, `savePdf`. Keeping it separate lets the checks be tested without rendering.

### How the screen treats permissions

- Buttons the person may not use are not drawn (for example Print labels needs export, Deleted items needs archive, Pricing tab needs price read).
- Files are fetched with the person's sign-in as blobs, never as bare links, so pictures and PDFs respect permissions.
- A plan limit (HTTP 402) shows in the normal error message. There is no upgrade screen yet.

### Tests

230 tests in 18 files, all passing with `npx vitest run src/pages/catalogue --environment jsdom` (a plain `vitest run` fails many of them; `npm test` sets jsdom). `tsc` shows only two warnings in `fuel/TanksTab.tsx`, which are not part of the catalogue.

| File | Tests | Covers |
| --- | --- | --- |
| `Catalogue.test.tsx` | 66 | Items, categories, units, attributes, sidebar permissions |
| `CataloguePricing.test.tsx` | 28 | Price lists, changes, approvals |
| `CatalogueVariants.test.tsx` | 19 | Variants matrix |
| `CatalogueQuality.test.tsx` | 15 | Data quality, suggestions, approvals |
| `CatalogueDashboard.test.tsx` | 14 | Dashboard, Product 360, product sheet |
| `CatalogueMedia.test.tsx` | 14 | Pictures, package tab, thumbnails |
| `CatalogueReports.test.tsx` | 14 | Reports |
| `CatalogueImport.test.tsx` | 13 | Import and export |
| `CatalogueChannels.test.tsx` | 12 | Channels |
| `TaxClass.test.tsx` | 6 | Tax class selector |
| Others (8 files) | 29 | Barcodes, packs, labels, price sheet, restore, history names, new item price, kit |

## Integration with other modules

Other modules reach the catalogue only through `CatalogueFacade` (and the small types next to it). In the other direction, the catalogue asks other modules one question, through the `CatalogueUsage` hook. Supply chain still reads the catalogue tables directly.

### What the catalogue offers

| Facade method | Returns | Used by |
| --- | --- | --- |
| `searchItems(tenant, query)` | Sellable items matching a search | Quotes, pickers |
| `findItemById(tenant, id)` | Name, SKU, barcode, unit, default price, VAT rate and exempt flag, status | Invoicing, quotes, POS |
| `findItemByBarcode(tenant, code)` | A sellable item by its main or extra barcode | POS till |
| `priceLists(tenant)` | Price lists (id, code, name, default) | Invoicing customer price lists |
| `pricesOnList(tenant, listId, itemIds)` | The price of each item on a list | Invoicing customer price lists |
| `saleTerms(tenant, id)` | Name, status and minimum price | Invoicing sale check |
| `packsOf(tenant, id)` | Pack sizes of an item | Nobody yet |

The minimum price is returned only so callers can compare against it. It is never put in a message to a user.

### What the catalogue asks

`CatalogueUsage.openUses(tenant, itemId)` is called before an item is deleted. Invoicing implements it (`InvoicingCatalogueUsage`) and answers with open quotes (draft or sent) and active or paused recurring schedules. Any module that keeps item ids can add its own implementation.

### What other modules do with it today

| Module | Uses | Does not use yet |
| --- | --- | --- |
| Invoicing, quotes and recurring | Item picker. VAT rate from the item (`DocumentVatPolicy`). A sale check that refuses an item that is not ACTIVE or a price below the minimum, after discount (`CatalogueSaleCheck`). Per-customer price list: pick a list for a customer and read the item prices on it (`CustomerPriceListService`, table `inv_customer_price_list`). Delete check via `CatalogueUsage`. | Pack sizes. Checking the price a user typed against the customer's list. |
| POS | Item by barcode (including extra barcodes), item name, VAT rate | Price lists, status check at the till, minimum price, packages and channels as a source of what to sell |
| Supply chain | Reads `catalogue_items` with SQL for category, cost and replenishment | Replenishment skips discontinued, archived and deleted items (since CAT-3). Savings and procurement policy still read the table with SQL and ignore status. This module should stop using raw SQL. |
| Warehousing, fuel and others | Nothing |  |

### Events

- Consumes `TenantCreatedEvent` (identity) to set up defaults for a new tenant.
- Publishes `CatalogueItemChanged` for item changes, before commit. No module listens.

### Module boundary

`catalogue/package-info.java` allows dependencies on `shared`, `notifications` (and its public parts), `identity` and `admin`. Invoicing and POS declare a dependency on `catalogue`. `ArchitectureVerificationTest` has not been run since these dependencies were added.

## Configuration, jobs and operations

### What it needs to run

- Java 21, Spring Boot 3.4.5, PostgreSQL 16, Flyway. On your machine the database is `handyflow` on `localhost:5433`.
- `ddl-auto: validate`. Hibernate checks every table at startup, so a missing migration stops the application with "missing table". That is how the missing V1014 showed up.
- Flyway `out-of-order: true`, so a migration with a lower number than the latest applied one still runs.
- The `pg_trgm` extension is used for search indexes (V1012). Without it the migration continues with a notice and search still works, only slower on large catalogues.
- Libraries used by the catalogue's documents: Thymeleaf (plain, not the Spring starter), OpenHTMLtoPDF with PDFBox, jsoup and ZXing.
- File bytes go through the shared document store (database provider, 20 MB maximum). Multipart uploads are capped at 10 MB in `application.yaml`.

### Settings

| Setting | Default | Meaning |
| --- | --- | --- |
| `handyflow.catalogue.entitlements` | `off` | `off`, `report` or `enforce`. Not in `application.yaml`; add it under `handyflow: catalogue:` to change it. |
| Per tenant, in the screen | price approval off, item approval off | `CATALOGUE_ADMIN` turns them on (table `catalogue_settings`) |

### Background jobs

| Job | When | Does |
| --- | --- | --- |
| `CataloguePriceScheduler.applyDue` | Every day at 00:05, Africa/Johannesburg | Applies price changes due today. Runs under a `SchedulerLease` so only one server does it. One bad change is logged and retried the next night; it does not block others. Sends the digest per tenant afterwards. |

There is no other scheduled work. Import and export run inside the request, so a 2,000-row file holds a request open.

### Logs to know

- `CATALOGUE-ENTITLEMENT-REPORT tenant=... <problem>` when a plan limit would have refused something (report mode).
- `Scheduled catalogue prices: N applied, M failed`.
- `Could not make a thumbnail, sending the original` when a picture could not be shrunk.
- `Catalogue defaults ready` or `not created at sign-up` for new tenants.
- `Could not alert catalogue approvers` when a notification failed (the action still succeeded).

### Applying a build chunk

Work was delivered as numbered zips (`cat-chunk-N.zip`) with notes. Later zips contain earlier edits to the same file, so apply them in order.

1. Copy **every** file from the zip into the repository at the same path, not only the `.java` files. Two real failures came from files that were not copied: the V1014 migration (startup failed with a missing table) and `price-list.html` (the price list PDF returned an error).
2. Test files go under `src/test/java`. Three test files were once copied into `src/main/java` and broke the build.
3. Run `mvn spring-boot:run "-Dspring-boot.run.profiles=dev"`. Compilation of about 8,200 main and 1,700 test files and startup take around two and a half minutes.
4. Watch for Flyway lines: "Successfully applied N migration" and the final version (v1015 for the catalogue).

### Checks to run

| What | Command | Notes |
| --- | --- | --- |
| Backend | `mvn test` in `platform` | Includes the pure rules tests and the source-reading wiring tests |
| Catalogue web tests | `npx vitest run src/pages/catalogue --environment jsdom` | 230 tests |
| Types | `npx tsc -p tsconfig.app.json --noEmit` | Only `fuel/TanksTab.tsx` warnings expected |
| Boundaries | `ArchitectureVerificationTest` | Not run since `admin` and `identity` were added as dependencies |

## Testing and verification status

No backend test has been run on your machine. `mvn spring-boot:run` compiles the tests but does not run them. What has been checked, and where, is below.

| Check | Result | Where |
| --- | --- | --- |
| Main code compiles (8,217 files) and test code compiles (1,724 files) | Passed after three fixes | Your machine |
| Application starts, Flyway applies V1012 to V1015, Hibernate schema check passes | Passed | Your machine |
| Repository queries are valid (Spring Data checks them at startup) | Passed, including the new deleted-item, extra-barcode and usage queries | Your machine |
| Login and a first page load | Worked | Your machine |
| 205 pure rules tests in `domain/model` | Pass | A stub harness here, without Spring |
| 49 source-reading wiring and permission-parity tests | Pass | The same harness |
| About 203 Mockito service tests (`CatalogueServiceTest` 38, `CataloguePricingServiceTest` 35 and so on) | **Never run** | Need Maven and Mockito |
| 230 web tests | Pass | Here, with jsdom |
| `tsc` | Clean apart from two unrelated `fuel` warnings | Here |
| Price list PDF, labels PDF, product sheet PDF, thumbnails | **Never seen rendered** | Need a manual check |
| `ArchitectureVerificationTest` | **Not run** |  |
| Any migration against a copy of production data | **Not done** |  |

**What a wiring test is.** The Spring services cannot be built in the harness (Maven Central is not reachable from it), so a wiring test reads the source file and checks that the right call is made in the right order, for example that the plan check comes before the save. It catches a missing or misplaced call, not a wrong result.

**First things to check by hand**

1. Price list, labels and product sheet PDFs open and look right (start with a long list and a sheet with a picture).
2. Barcodes tab: add a valid code, an invalid check digit, a duplicate, and generate an in-store one.
3. Pack sizes: add and remove.
4. Delete an item that is on an open quote (refused with the quote number), then one that is free, then restore it.
5. Picture upload with a large phone photo and a PNG with transparency; check the small preview.
6. Propose a price change as one user and approve as another; check the notification arrives.
7. Import a small CSV with a dry run first.

**Known limits of this checking**

- The pure rules are well covered. How the services behave inside a transaction, with real data, is not.
- Migrations were written to be repeatable but have only been applied to your development database.

## Build history

The work was done in 19 numbered chunks. Each came as a zip plus notes (`CAT-CHUNK-N-NOTES.md`). Every chunk after the first fixes a finding in the audit of 23 November 2026.

| Chunk | Delivered | Migration |
| --- | --- | --- |
| CAT-1 | Price approval for new items and variants: without the price permission a new item starts at R0.00 as a draft, and a variant can only use the main item's price |  |
| CAT-2 | Tax classes (Standard, Zero-rated, Exempt) in place of a free VAT percentage |  |
| CAT-3 | Quotes and invoices refuse items that are not ACTIVE or are priced under the minimum (`saleTerms`); replenishment skips dead items |  |
| CAT-4 | Pickers capped at 200 with safe search, trigram indexes, category counts in one query, defaults created safely on first open | V1012 |
| CAT-5 | Alerts to approvers and requesters; history shows who did each change |  |
| CAT-6 | Scheduled prices cannot overwrite a later edit; one transaction per change; one server runs the job |  |
| CAT-7 | One permission matrix for sidebar and API (approvers can open what they approve); cost and margin hidden without price-read; exports written to the history |  |
| CAT-8 | Variants return with their parent; an item in a package or on a channel cannot be deleted |  |
| CAT-9 | Customer price list PDF |  |
| CAT-10 | Barcode and shelf labels PDF with ZXing |  |
| CAT-11 | Deleted items list and restore |  |
| CAT-12 | Extra barcodes, GS1 check digits, in-store EAN-13 codes | V1013 |
| CAT-13 | Pack sizes (box of 12) and `packsOf` for other modules | V1014 |
| CAT-14 | Product sheet PDF |  |
| CAT-15 | Nightly digest of applied prices; alert when an import has problems |  |
| CAT-16 | Units and Retail list created when a tenant is created |  |
| CAT-17 | Plan limits by tier, off by default; tier lookup in admin; `/plan` | V1015 |
| CAT-18 | Delete refused while an item is on an open quote or running schedule (`CatalogueUsage`) |  |
| CAT-19 | Picture thumbnails (`?thumb=`) |  |

### Problems met while applying the chunks

See the Troubleshooting section for the fixes: three test files copied into the wrong folder, a lambda that needed a final variable in the label service, the V1014 migration not copied, and the price list template not copied.

## Known gaps and open decisions

### Open decisions (waiting on the owner)

- **Tax classes.** Already built (CAT-2: Standard, Zero-rated, Exempt). The open question is whether to keep them as they are.
- **Unique item names.** Decide whether to drop the rule that two items cannot share a name.
- **Branch.** The audit sits on `feat/theme-token-phase0` at `2adec70`; `main` (`3361152`) still has the old 13-file catalogue. The work is uncommitted on top of remote head `887ca73`. Choose which branch to build on.

### Not done

| Area | Gap |
| --- | --- |
| POS | Does not use price lists, minimum price, status, packages or channels. It reads only name, VAT and barcode. |
| Supply chain | Still reads `catalogue_items` with raw SQL (`ScmSavingsService`, `ProcurementPolicy`, `ReplenishmentService`). Cost from goods received is not written back. |
| Pack sizes | `packsOf` exists but no other module uses it yet. |
| Import | No `.xlsx`; CSV only, synchronous, 2,000-row cap. |
| Export and reports | Run in memory over the whole catalogue; no async job. |
| Money | Two decimals only; no 4-decimal unit costs. |
| Restore | Items only. Deleted categories, units and price lists cannot be restored. |
| Images | Thumbnails are done (CAT-19) but the items list does not show them, and media still lives in Postgres. |
| Integrations | No change feed (outbox), API keys, webhooks or connectors. |
| Delete checks | `CatalogueUsage` is implemented for invoicing only; POS and stock have none. |
| Plans | Limits exist and are off by default; there is no plan or upgrade screen. |

### Not yet proven

`mvn test` has never been run, so the roughly 203 Mockito service tests are unproven. The PDF output (price list, labels, product sheet), the thumbnail code and `ArchitectureVerificationTest` have not been exercised end to end. See Testing and verification status.

## Troubleshooting

| Symptom | Cause | Fix |
| --- | --- | --- |
| Startup fails: relation `catalogue_item_packs` does not exist | V1014 was not copied into `src/main/resources/db/migration`. With `ddl-auto: validate` a missing table stops startup. | Copy the migration from the chunk zip and restart. Flyway runs with `out-of-order: true`, so a late file still applies. |
| Same failure for another table or the tiers | Another migration (V1012 to V1015) was not copied. | Check the folder against the chunk notes. Non-Java files in a zip are the ones most often missed. |
| Price list PDF: `ClassLoader resource "documents/price-list.html" could not be resolved` | The template was not copied. | Extract `price-list.html` from `cat-chunk-9.zip` into `src\main\resources\documents\`. Labels and product sheet need `labels.html` and `product-sheet.html` in the same folder. |
| Tests are not found or break compilation | Test files copied into `src/main` instead of `src/test`. | Move them under `src/test/java` with the same package path. |
| `CatalogueLabelService` fails to compile: local variables referenced from a lambda must be final | A variable used inside a lambda was reassigned. | Copy it to a `final` local before the lambda. |
| Duplicate field error in a service | A chunk was applied twice or on top of an edited file, adding the same private field again. | Keep one declaration of each optional injected field. |
| Search is slow or errors on `similarity` | The `pg_trgm` extension is missing. | Enable it in Postgres; V1012 expects it for the trigram indexes. |
| A new tenant has no units or Retail list | Defaults are created when the tenant is created (CAT-16) or on first open. The listener logs a warning and carries on if it fails. | Open the catalogue once; first-open creates them. Check the log for the warning. |
| Create or edit returns 402 | Plan limits are on (`handyflow.catalogue.entitlements=enforce`) and the tenant's tier does not allow it. | Check `GET /api/v1/catalogue/plan`. Set the value to `report` to log without blocking, or `off`. |
| Scheduled prices were not applied | The job runs at 00:05 Africa/Johannesburg and one server holds the lease. A change is cancelled with a reason if the price was edited after scheduling. | Read the change's cancel reason and propose it again. |
| Item cannot be deleted | It is in a live package, on a channel, or on an open quote or running schedule. | The message names the blockers. Remove the item from them first. |
