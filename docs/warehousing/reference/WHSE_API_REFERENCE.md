# Warehousing API reference (generated)

Snapshot as of patch 0938: 220 endpoints in 32 controllers. Rights are shown without the `WAREHOUSING_` prefix (`hasRole` and portal rights as written). Read from source, not from a running system.


## WhseAdjustmentApprovalController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/adjustment-requests/pending` | MANAGE / ADMIN / ADJUST_APPROVE | `pending` |
| GET | `/api/v1/warehousing/adjustment-approval-threshold` | READ / MANAGE / ADMIN | `threshold` |
| PUT | `/api/v1/warehousing/adjustment-approval-threshold` | ADMIN | `setThreshold` |
| POST | `/api/v1/warehousing/inventory/{id}/adjustment-requests` | MANAGE / ADMIN | `request` |
| POST | `/api/v1/warehousing/adjustment-requests/{id}/approve` | ADJUST_APPROVE | `approve` |
| POST | `/api/v1/warehousing/adjustment-requests/{id}/reject` | ADJUST_APPROVE | `reject` |
| POST | `/api/v1/warehousing/adjustment-requests/{id}/cancel` | MANAGE / ADMIN | `cancel` |

## WhseBillingController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/clients/{clientId}/billing-invoices` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/billing-invoices/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/api/v1/warehousing/clients/{clientId}/billing-invoices/generate` | ADMIN | `generateInvoice` |
| POST | `/api/v1/warehousing/billing-invoices/{id}/approve` | BILLING_APPROVE | `approve` |
| POST | `/api/v1/warehousing/billing-invoices/{id}/reject` | BILLING_APPROVE | `reject` |
| POST | `/api/v1/warehousing/billing-invoices/{id}/payments` | MANAGE / ADMIN | `recordPayment` |
| GET | `/api/v1/warehousing/billing-invoices/{id}/pdf` | READ / MANAGE / ADMIN | `invoicePdf` |
| GET | `/api/v1/warehousing/clients/{clientId}/inventory-statement/pdf` | READ / MANAGE / ADMIN | `exportInventoryStatement` |

## WhseBillingDayController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/billing-day-rules` | READ / MANAGE / ADMIN | `view` |
| POST | `/api/v1/warehousing/billing-day-rules` | ADMIN | `add` |
| POST | `/api/v1/warehousing/billing-day-rules/holidays` | ADMIN | `addHoliday` |
| POST | `/api/v1/warehousing/billing-day-rules/holidays/south-africa` | ADMIN | `addSouthAfricanHolidays` |
| DELETE | `/api/v1/warehousing/billing-day-rules/holidays/{date}` | ADMIN | `removeHoliday` |

## WhseController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/profile` | READ / MANAGE / ADMIN | `getProfile` |
| PUT | `/api/v1/warehousing/profile` | MANAGE / ADMIN | `upsertProfile` |
| GET | `/api/v1/warehousing/clients` | READ / MANAGE / ADMIN | `getClients` |
| GET | `/api/v1/warehousing/clients/all` | READ / MANAGE / ADMIN | `getAllClients` |
| GET | `/api/v1/warehousing/clients/{id}` | READ / MANAGE / ADMIN | `getClient` |
| POST | `/api/v1/warehousing/clients` | MANAGE / ADMIN | `createClient` |
| PUT | `/api/v1/warehousing/clients/{id}` | MANAGE / ADMIN | `updateClient` |
| POST | `/api/v1/warehousing/clients/{id}/deactivate` | MANAGE / ADMIN | `deactivateClient` |
| POST | `/api/v1/warehousing/clients/{id}/reactivate` | MANAGE / ADMIN | `reactivateClient` |
| DELETE | `/api/v1/warehousing/clients/{id}` | ADMIN | `deleteClient` |

## WhseCycleCountController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/cycle-counts` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/cycle-counts/accuracy` | READ / MANAGE / ADMIN | `accuracy` |
| GET | `/api/v1/warehousing/cycle-counts/{id}` | READ / MANAGE / ADMIN | `detail` |
| POST | `/api/v1/warehousing/cycle-counts` | MANAGE / ADMIN | `create` |
| PUT | `/api/v1/warehousing/cycle-counts/{id}/lines/{lineId}` | MANAGE / ADMIN | `count` |
| POST | `/api/v1/warehousing/cycle-counts/{id}/submit` | MANAGE / ADMIN | `submit` |
| POST | `/api/v1/warehousing/cycle-counts/{id}/lines/{lineId}/approve` | COUNT_APPROVE | `approve` |
| POST | `/api/v1/warehousing/cycle-counts/{id}/lines/{lineId}/reject` | COUNT_APPROVE | `reject` |
| POST | `/api/v1/warehousing/cycle-counts/{id}/close` | MANAGE / ADMIN | `close` |
| POST | `/api/v1/warehousing/cycle-counts/{id}/cancel` | MANAGE / ADMIN | `cancel` |

## WhseDispatchController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/dispatch/ready-orders` | READ / MANAGE / ADMIN | `ready` |
| GET | `/api/v1/warehousing/dispatch/manifests` | READ / MANAGE / ADMIN | `list` |
| POST | `/api/v1/warehousing/dispatch/manifests` | MANAGE / ADMIN | `create` |
| GET | `/api/v1/warehousing/dispatch/manifests/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/api/v1/warehousing/dispatch/manifests/{id}/orders` | MANAGE / ADMIN | `addOrder` |
| DELETE | `/api/v1/warehousing/dispatch/manifests/{id}/orders/{orderId}` | MANAGE / ADMIN | `removeOrder` |
| POST | `/api/v1/warehousing/dispatch/manifests/{id}/start-loading` | MANAGE / ADMIN | `startLoading` |
| POST | `/api/v1/warehousing/dispatch/manifests/{id}/dispatch` | MANAGE / ADMIN | `dispatch` |
| POST | `/api/v1/warehousing/dispatch/manifests/{id}/cancel` | MANAGE / ADMIN | `cancel` |
| GET | `/api/v1/warehousing/dispatch/manifests/{id}/pdf` | READ / MANAGE / ADMIN | `pdf` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/delivery` | MANAGE / ADMIN | `recordDelivery` |
| GET | `/api/v1/warehousing/outbound-orders/{id}/delivery` | READ / MANAGE / ADMIN | `delivery` |

## WhseDockController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/dock-appointments` | READ / MANAGE / ADMIN | `list` |
| POST | `/api/v1/warehousing/dock-appointments` | MANAGE / ADMIN | `book` |
| PUT | `/api/v1/warehousing/dock-appointments/{id}/slot` | MANAGE / ADMIN | `move` |
| POST | `/api/v1/warehousing/dock-appointments/{id}/arrived` | MANAGE / ADMIN | `arrived` |
| POST | `/api/v1/warehousing/dock-appointments/{id}/at-dock` | MANAGE / ADMIN | `atDock` |
| POST | `/api/v1/warehousing/dock-appointments/{id}/complete` | MANAGE / ADMIN | `complete` |
| POST | `/api/v1/warehousing/dock-appointments/{id}/cancel` | MANAGE / ADMIN | `cancel` |
| POST | `/api/v1/warehousing/dock-appointments/{id}/no-show` | MANAGE / ADMIN | `noShow` |

## WhseFloorMapController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/floor-map` | READ / MANAGE / ADMIN | `map` |
| POST | `/api/v1/warehousing/floor-map/generate/preview` | MANAGE / ADMIN | `preview` |
| POST | `/api/v1/warehousing/floor-map/generate` | MANAGE / ADMIN | `generate` |
| PUT | `/api/v1/warehousing/floor-map/locations/{id}/layout` | MANAGE / ADMIN | `layout` |
| POST | `/api/v1/warehousing/floor-map/cells/move` | MANAGE / ADMIN | `move` |
| POST | `/api/v1/warehousing/floor-map/cells/edit` | MANAGE / ADMIN | `edit` |
| POST | `/api/v1/warehousing/floor-map/cells/add-levels` | MANAGE / ADMIN | `addLevels` |
| POST | `/api/v1/warehousing/floor-map/aisles/extend` | MANAGE / ADMIN | `extend` |

## WhseInboundShipmentController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/clients/{clientId}/inbound-shipments` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/inbound-shipments/{id}` | READ / MANAGE / ADMIN | `get` |
| GET | `/api/v1/warehousing/inbound-shipments/{id}/lines` | READ / MANAGE / ADMIN | `listLines` |
| POST | `/api/v1/warehousing/clients/{clientId}/inbound-shipments` | MANAGE / ADMIN | `create` |
| POST | `/api/v1/warehousing/inbound-shipments/{id}/lines/{lineId}/receive` | MANAGE / ADMIN | `receiveLine` |
| POST | `/api/v1/warehousing/inbound-shipments/{id}/cancel` | MANAGE / ADMIN | `cancel` |
| POST | `/api/v1/warehousing/inbound-shipments/{id}/evidence` | MANAGE / ADMIN | `attachEvidence` |
| GET | `/api/v1/warehousing/inbound-shipments/{id}/evidence` | READ / MANAGE / ADMIN | `listEvidence` |
| GET | `/api/v1/warehousing/inbound-shipments/{id}/evidence/{evidenceId}/download` | READ / MANAGE / ADMIN | `downloadEvidence` |

## WhseInventoryController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/clients/{clientId}/inventory` | READ / MANAGE / ADMIN | `listForClient` |
| GET | `/api/v1/warehousing/inventory/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/api/v1/warehousing/inventory/{id}/adjust` | MANAGE / ADMIN | `adjust` |
| POST | `/api/v1/warehousing/clients/{clientId}/inventory/status-change` | MANAGE / ADMIN | `changeStatus` |

## WhseItemController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/clients/{clientId}/items` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/clients/{clientId}/items/all` | READ / MANAGE / ADMIN | `listAll` |
| GET | `/api/v1/warehousing/items/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/api/v1/warehousing/clients/{clientId}/items` | MANAGE / ADMIN | `create` |
| PUT | `/api/v1/warehousing/items/{id}` | MANAGE / ADMIN | `update` |
| GET | `/api/v1/warehousing/items/by-barcode/{barcode}` | READ / MANAGE / ADMIN | `byBarcode` |
| POST | `/api/v1/warehousing/items/{id}/deactivate` | MANAGE / ADMIN | `deactivate` |
| POST | `/api/v1/warehousing/items/{id}/reactivate` | MANAGE / ADMIN | `reactivate` |
| DELETE | `/api/v1/warehousing/items/{id}` | ADMIN | `delete` |

## WhseLocationController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/locations` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/locations/{id}` | READ / MANAGE / ADMIN | `get` |
| POST | `/api/v1/warehousing/locations` | MANAGE / ADMIN | `create` |
| PUT | `/api/v1/warehousing/locations/{id}` | MANAGE / ADMIN | `update` |
| POST | `/api/v1/warehousing/locations/{id}/deactivate` | MANAGE / ADMIN | `deactivate` |
| POST | `/api/v1/warehousing/locations/{id}/reactivate` | MANAGE / ADMIN | `reactivate` |
| DELETE | `/api/v1/warehousing/locations/{id}` | ADMIN | `delete` |

## WhseLotController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/lots` | READ / MANAGE / ADMIN | `lots` |
| GET | `/api/v1/warehousing/lots/expiry-report` | READ / MANAGE / ADMIN | `expiry` |
| POST | `/api/v1/warehousing/lots/{id}/block` | MANAGE / ADMIN | `block` |
| POST | `/api/v1/warehousing/lots/{id}/unblock` | MANAGE / ADMIN | `unblock` |
| PUT | `/api/v1/warehousing/items/{id}/tracking` | MANAGE / ADMIN | `tracking` |

## WhseOperationsController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/operations/summary` | READ / MANAGE / ADMIN | `summary` |
| GET | `/api/v1/warehousing/operations/trend` | READ / MANAGE / ADMIN | `trend` |
| GET | `/api/v1/warehousing/operations/inventory` | READ / MANAGE / ADMIN | `inventory` |
| GET | `/api/v1/warehousing/operations/movements` | READ / MANAGE / ADMIN | `movements` |
| GET | `/api/v1/warehousing/operations/stock-alerts` | READ / MANAGE / ADMIN | `stockAlerts` |
| GET | `/api/v1/warehousing/operations/reservations` | READ / MANAGE / ADMIN | `reservations` |

## WhseOutboundOrderController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/clients/{clientId}/outbound-orders` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/outbound-orders/{id}` | READ / MANAGE / ADMIN | `get` |
| GET | `/api/v1/warehousing/outbound-orders/{id}/lines` | READ / MANAGE / ADMIN | `listLines` |
| POST | `/api/v1/warehousing/clients/{clientId}/outbound-orders` | MANAGE / ADMIN | `create` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/start-picking` | MANAGE / ADMIN | `startPicking` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/lines/{lineId}/pick` | MANAGE / ADMIN | `markLinePicked` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/pack` | MANAGE / ADMIN | `markPacked` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/ship` | MANAGE / ADMIN | `markShipped` |
| GET | `/api/v1/warehousing/outbound-orders/{id}/lot-allocations` | READ / MANAGE / ADMIN | `lotAllocations` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/reallocate-lots` | MANAGE / ADMIN | `reallocateLots` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/cancel` | MANAGE / ADMIN | `cancel` |
| GET | `/api/v1/warehousing/outbound-orders/{id}/packing-slip/pdf` | READ / MANAGE / ADMIN | `exportPackingSlip` |
| POST | `/api/v1/warehousing/outbound-orders/{id}/evidence` | MANAGE / ADMIN | `attachEvidence` |
| GET | `/api/v1/warehousing/outbound-orders/{id}/evidence` | READ / MANAGE / ADMIN | `listEvidence` |

## WhsePackageController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/package` | READ / MANAGE / ADMIN | `usage` |
| GET | `/api/v1/admin/warehousing/packages` | SUPERADMIN | `packages` |
| GET | `/api/v1/admin/warehousing/tenants/{tenantId}/package` | SUPERADMIN | `tenantUsage` |
| PUT | `/api/v1/admin/warehousing/tenants/{tenantId}/package` | SUPERADMIN | `assign` |
| GET | `/api/v1/admin/warehousing/billing-check` | SUPERADMIN | `billingCheck` |
| GET | `/api/v1/admin/warehousing/tenants/{tenantId}/overrides` | SUPERADMIN | `overrides` |
| POST | `/api/v1/admin/warehousing/tenants/{tenantId}/overrides` | SUPERADMIN | `addOverride` |
| DELETE | `/api/v1/admin/warehousing/tenants/{tenantId}/overrides/{id}` | SUPERADMIN | `revokeOverride` |

## WhsePackingController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/packing/orders/{orderId}` | READ / MANAGE / ADMIN | `summary` |
| POST | `/api/v1/warehousing/packing/orders/{orderId}/packages` | MANAGE / ADMIN | `create` |
| POST | `/api/v1/warehousing/packing/orders/{orderId}/pack-remaining` | MANAGE / ADMIN | `packRemaining` |
| PUT | `/api/v1/warehousing/packing/packages/{packageId}/items` | MANAGE / ADMIN | `setItem` |
| POST | `/api/v1/warehousing/packing/packages/{packageId}/close` | MANAGE / ADMIN | `close` |
| POST | `/api/v1/warehousing/packing/packages/{packageId}/reopen` | MANAGE / ADMIN | `reopen` |
| DELETE | `/api/v1/warehousing/packing/packages/{packageId}` | MANAGE / ADMIN | `delete` |
| GET | `/api/v1/warehousing/packing/packages/{packageId}/label/pdf` | READ / MANAGE / ADMIN | `label` |

## WhsePortalAdminController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/clients/{clientId}/portal-access` | READ / MANAGE / ADMIN | `list` |
| POST | `/api/v1/warehousing/clients/{clientId}/portal-access` | MANAGE / ADMIN | `invite` |
| POST | `/api/v1/warehousing/clients/{clientId}/portal-access/{grantId}/revoke` | MANAGE / ADMIN | `revoke` |

## WhsePortalAuthController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| POST | `/api/v1/warehousing/portal/auth/register` | public | `register` |
| POST | `/api/v1/warehousing/portal/auth/login` | public | `login` |

## WhsePortalDataController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/portal/clients` | PORTAL_USER | `getMyClients` |
| GET | `/api/v1/warehousing/portal/clients/{clientId}/inventory` | PORTAL_USER | `getMyInventory` |
| GET | `/api/v1/warehousing/portal/clients/{clientId}/inbound-shipments` | PORTAL_USER | `getMyInboundShipments` |
| GET | `/api/v1/warehousing/portal/clients/{clientId}/outbound-orders` | PORTAL_USER | `getMyOutboundOrders` |
| GET | `/api/v1/warehousing/portal/clients/{clientId}/billing-invoices` | PORTAL_USER | `getMyBillingInvoices` |

## WhseReceivingController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| POST | `/api/v1/warehousing/inbound-shipments/{id}/lines/{lineId}/receipts` | MANAGE / ADMIN | `receive` |
| POST | `/api/v1/warehousing/inbound-shipments/{id}/unexpected-lines` | MANAGE / ADMIN | `unexpected` |
| GET | `/api/v1/warehousing/inbound-shipments/{id}/receipts` | READ / MANAGE / ADMIN | `receipts` |
| GET | `/api/v1/warehousing/inbound-shipments/{id}/discrepancies` | READ / MANAGE / ADMIN | `discrepancies` |
| POST | `/api/v1/warehousing/inbound-shipments/{id}/close` | MANAGE / ADMIN | `close` |
| GET | `/api/v1/warehousing/receiving/inspection-queue` | READ / MANAGE / ADMIN | `queue` |
| POST | `/api/v1/warehousing/receiving/receipts/{receiptId}/inspect` | QC_RELEASE | `inspect` |

## WhseReplenController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/replenishment/rules` | READ / MANAGE / ADMIN | `rules` |
| PUT | `/api/v1/warehousing/replenishment/rules` | MANAGE / ADMIN | `save` |
| DELETE | `/api/v1/warehousing/replenishment/rules/{id}` | MANAGE / ADMIN | `delete` |
| POST | `/api/v1/warehousing/replenishment/sync` | MANAGE / ADMIN | `sync` |

## WhseReturnsController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/returns` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/returns/{id}` | READ / MANAGE / ADMIN | `detail` |
| POST | `/api/v1/warehousing/returns` | MANAGE / ADMIN | `create` |
| POST | `/api/v1/warehousing/returns/{id}/lines/{lineId}/receive` | MANAGE / ADMIN | `receive` |
| POST | `/api/v1/warehousing/returns/{id}/close` | MANAGE / ADMIN | `close` |
| POST | `/api/v1/warehousing/returns/{id}/cancel` | MANAGE / ADMIN | `cancel` |

## WhseScanController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/scan/resolve` | READ / MANAGE / ADMIN | `resolve` |
| GET | `/api/v1/warehousing/scan/locations/{id}/stock` | READ / MANAGE / ADMIN | `locationStock` |
| GET | `/api/v1/warehousing/scan/items/{id}/stock` | READ / MANAGE / ADMIN | `itemStock` |
| GET | `/api/v1/warehousing/scan/lots/{id}/stock` | READ / MANAGE / ADMIN | `lotStock` |
| PUT | `/api/v1/warehousing/scan/locations/{id}/barcode` | MANAGE / ADMIN | `setBarcode` |

## WhseSerialController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| PUT | `/api/v1/warehousing/items/{id}/serial-tracking` | MANAGE / ADMIN | `track` |
| GET | `/api/v1/warehousing/serials/orders/{orderId}` | READ / MANAGE / ADMIN | `orderLines` |
| POST | `/api/v1/warehousing/serials/pick` | MANAGE / ADMIN | `pick` |
| POST | `/api/v1/warehousing/serials/unpick` | MANAGE / ADMIN | `unpick` |
| GET | `/api/v1/warehousing/serials/{id}` | READ / MANAGE / ADMIN | `trace` |

## WhseSettingsController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/settings` | READ / MANAGE / ADMIN | `get` |
| PUT | `/api/v1/warehousing/settings` | ADMIN | `update` |

## WhseSlottingController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/slotting/suggestions` | READ / MANAGE / ADMIN | `suggestions` |
| POST | `/api/v1/warehousing/slotting/moves` | MANAGE / ADMIN | `move` |

## WhseStockAlertController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/stock-alerts` | READ / MANAGE / ADMIN | `list` |
| POST | `/api/v1/warehousing/stock-alerts/{id}/acknowledge` | MANAGE / ADMIN | `acknowledge` |
| POST | `/api/v1/warehousing/stock-alerts/{id}/resolve` | MANAGE / ADMIN | `resolve` |
| GET | `/api/v1/warehousing/stock-alerts/thresholds` | READ / MANAGE / ADMIN | `thresholds` |
| PUT | `/api/v1/warehousing/stock-alerts/thresholds` | MANAGE / ADMIN | `setThreshold` |
| DELETE | `/api/v1/warehousing/stock-alerts/thresholds` | MANAGE / ADMIN | `clearThreshold` |

## WhseTariffController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/storage-tariffs` | READ / MANAGE / ADMIN | `tariffs` |
| POST | `/api/v1/warehousing/storage-tariffs` | ADMIN | `addTariff` |
| GET | `/api/v1/warehousing/billing-terms` | READ / MANAGE / ADMIN | `terms` |
| POST | `/api/v1/warehousing/billing-terms` | ADMIN | `addTerms` |
| GET | `/api/v1/warehousing/tariff-requests/pending` | ADMIN / TARIFF_APPROVE | `pendingRequests` |
| GET | `/api/v1/warehousing/tariff-approval-rule` | READ / MANAGE / ADMIN | `rule` |
| PUT | `/api/v1/warehousing/tariff-approval-rule` | ADMIN | `setRule` |
| POST | `/api/v1/warehousing/tariff-requests/{id}/approve` | TARIFF_APPROVE | `approve` |
| POST | `/api/v1/warehousing/tariff-requests/{id}/reject` | TARIFF_APPROVE | `reject` |
| POST | `/api/v1/warehousing/tariff-requests/{id}/cancel` | ADMIN | `cancel` |

## WhseTaskController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/tasks` | READ / MANAGE / ADMIN | `list` |
| GET | `/api/v1/warehousing/tasks/summary` | READ / MANAGE / ADMIN | `summary` |
| POST | `/api/v1/warehousing/tasks/putaway/sync` | MANAGE / ADMIN | `sync` |
| GET | `/api/v1/warehousing/tasks/{id}/suggestions` | READ / MANAGE / ADMIN | `suggestions` |
| POST | `/api/v1/warehousing/tasks/{id}/claim` | MANAGE / ADMIN | `claim` |
| POST | `/api/v1/warehousing/tasks/{id}/release` | MANAGE / ADMIN | `release` |
| POST | `/api/v1/warehousing/tasks/{id}/complete` | MANAGE / ADMIN | `complete` |
| POST | `/api/v1/warehousing/tasks/{id}/resolve-short` | MANAGE / ADMIN | `resolveShort` |
| POST | `/api/v1/warehousing/tasks/{id}/cancel` | MANAGE / ADMIN | `cancel` |

## WhseWarehouseController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/warehouses` | READ / MANAGE / ADMIN | `list` |
| POST | `/api/v1/warehousing/warehouses` | ADMIN | `create` |
| PUT | `/api/v1/warehousing/warehouses/{id}` | ADMIN | `update` |
| POST | `/api/v1/warehousing/warehouses/{id}/make-default` | ADMIN | `makeDefault` |
| POST | `/api/v1/warehousing/warehouses/{id}/deactivate` | ADMIN | `deactivate` |
| POST | `/api/v1/warehousing/warehouses/{id}/activate` | ADMIN | `activate` |

## WhseWebhookController

| Verb | Path | Right | Method |
| --- | --- | --- | --- |
| GET | `/api/v1/warehousing/webhooks/events` | ADMIN | `events` |
| GET | `/api/v1/warehousing/webhooks` | ADMIN | `list` |
| POST | `/api/v1/warehousing/webhooks` | ADMIN | `create` |
| PUT | `/api/v1/warehousing/webhooks/{id}` | ADMIN | `update` |
| DELETE | `/api/v1/warehousing/webhooks/{id}` | ADMIN | `delete` |
| POST | `/api/v1/warehousing/webhooks/{id}/resume` | ADMIN | `resume` |
| POST | `/api/v1/warehousing/webhooks/{id}/rotate-secret` | ADMIN | `rotate` |
| POST | `/api/v1/warehousing/webhooks/{id}/test` | ADMIN | `test` |
| GET | `/api/v1/warehousing/webhooks/deliveries` | ADMIN | `deliveries` |
| POST | `/api/v1/warehousing/webhooks/deliveries/{id}/redeliver` | ADMIN | `redeliver` |
