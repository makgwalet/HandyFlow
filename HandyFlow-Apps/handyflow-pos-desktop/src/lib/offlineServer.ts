import type { Item } from './cart'
import type { OfflineServerSettings, SnapshotAnswer, SyncSaleBody } from '../api/pos'
import type { OfflineSettings } from './offline'
import type { KV, QueuedSale } from './queue'
import type { PriceList } from './snapshot'

/** What the server last said about offline selling, kept so a till that is offline still knows the owner's limits. */
export interface ServerOfflineCache extends OfflineServerSettings { at: string }
const KEY = 'hf-pos.offline-server'

export function saveServerOffline(kv: KV, s: OfflineServerSettings, at = new Date()): void { kv.set(KEY, JSON.stringify({ ...s, at: at.toISOString() })) }
export function loadServerOffline(kv: KV): ServerOfflineCache | null {
  try {
    const v = JSON.parse(kv.get(KEY) ?? 'null')
    return v && typeof v === 'object' && typeof v.at === 'string' && typeof v.enabled === 'boolean' ? v : null
  } catch { return null }
}

/**
 * The offline rules this till works to. Once the server's settings are known they decide: the till can never be more generous than the server,
 * which would only get its sales refused. This till's own switch can still turn offline selling off for this till alone. Before the server has
 * ever been asked, the till's own settings stand as they did.
 */
export function effectiveOffline(local: OfflineSettings, server: OfflineServerSettings | null): OfflineSettings {
  if (!server) return local
  return {
    enabled: local.enabled && server.enabled && server.ready,
    maxSaleValue: server.maxSaleValue, maxTotalValue: server.maxTotalValue, maxSales: server.maxSales, maxSnapshotAgeHours: server.maxSnapshotAgeHours,
    deviceCode: local.deviceCode,
  }
}

const n = (v: unknown): number | null => (v == null || v === '' || !Number.isFinite(Number(v)) ? null : Number(v))

/** The server's price list as the till keeps it. An item with no usable price or VAT rate is counted as skipped, never sold. */
export function priceListFromSnapshot(a: SnapshotAnswer, at: Date): PriceList {
  const items: Item[] = []; let skipped = a.skipped ?? 0
  for (const r of a.items ?? []) {
    const price = n(r.sellingPrice), rate = n(r.vatRate)
    if (price == null || rate == null) { skipped++; continue }
    items.push({ catalogueItemId: r.catalogueItemId, itemName: r.itemName, sku: r.sku ?? null, barcode: r.barcode ?? null, sellingPrice: price, vatRate: rate, qtyOnHand: n(r.qtyOnHand) })
  }
  return { at: at.toISOString(), pricesIncludeVat: !!a.pricesIncludeVat, items, skipped, version: a.version, serverAt: a.generatedAt }
}

/** What to say about stock on a tile or cart line while offline. Stock is only as fresh as the last download; it never blocks a sale. */
export function stockHint(item: { qtyOnHand: number | null }, inCart: number, offline: boolean, downloadedAt: string | null): string | null {
  if (!offline || item.qtyOnHand == null) return null
  const when = downloadedAt ? new Date(downloadedAt).toLocaleString('en-ZA', { dateStyle: 'short', timeStyle: 'short' }) : 'the last download'
  if (inCart > item.qtyOnHand) return `Stock may be short: ${item.qtyOnHand} at ${when}`
  return `Stock ${item.qtyOnHand} at ${when}`
}

/** A queued sale in the shape the server's sync expects. Only items, prices and cash go: no customer, split, card or reference. */
export function toSyncSale(q: QueuedSale): SyncSaleBody {
  const items = Array.isArray(q.body.items) ? (q.body.items as Record<string, unknown>[]) : []
  return {
    clientTransactionId: q.id, localNumber: q.number, soldAt: q.at, cashSessionId: q.shiftId ?? null,
    paymentMethod: String(q.body.paymentMethod ?? 'CASH'), amountTendered: n(q.body.amountTendered), transactionDiscountPct: null, customerId: null, hasSplit: false,
    items: items.map((i) => ({ catalogueItemId: (i.catalogueItemId as string | null) ?? null, itemName: String(i.itemName ?? ''), qty: Number(i.qty), unitPrice: Number(i.unitPrice), discountPct: Number(i.discountPct ?? 0) })),
  }
}
