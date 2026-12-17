import { downloadPrices, offlineSettings, offlineSnapshot, syncOfflineSales } from '../api/pos'
import { isNetworkFailure, type OfflineSettings } from './offline'
import { effectiveOffline, loadServerOffline, priceListFromSnapshot, saveServerOffline, toSyncSale, type ServerOfflineCache } from './offlineServer'
import { deviceId } from './diskkv'
import { loadPrices, savePrices, type PriceList } from './snapshot'
import type { KV, SaleQueue } from './queue'

/** Asks the server for the owner's offline settings and keeps the answer. A network failure keeps the last answer; so does any refusal. */
export async function refreshOfflineServer(kv: KV): Promise<ServerOfflineCache | null> {
  try { saveServerOffline(kv, await offlineSettings()) } catch (e) { if (!isNetworkFailure(e)) { /* refused: keep the last answer */ } }
  return loadServerOffline(kv)
}

/**
 * Gets the price list. When the server has offline selling ready it is the server's snapshot (asking only for changes since the version held);
 * otherwise the ordinary download as before. A snapshot the server says is unchanged only renews the download time.
 */
export async function refreshPriceList(kv: KV, server: ServerOfflineCache | null, now = new Date()): Promise<PriceList> {
  const have = loadPrices(kv)
  if (server?.ready) {
    try {
      const a = await offlineSnapshot(have?.version ?? null)
      const list = a.unchanged && have ? { ...have, at: now.toISOString() } : priceListFromSnapshot(a, now)
      savePrices(kv, list); return list
    } catch (e) { if (isNetworkFailure(e)) throw e /* a refusal falls back to the ordinary download below */ }
  }
  const p = await downloadPrices()
  const list: PriceList = { at: now.toISOString(), pricesIncludeVat: p.pricesIncludeVat, items: p.items, skipped: p.skipped }
  savePrices(kv, list); return list
}

export interface SendReport { sent: number; held: number; failed: number; stoppedOffline: boolean }

/**
 * Sends what the till holds. A till that sells offline sends through the server's offline sync, one answer per sale;
 * a till with offline selling off sends each sale the ordinary way, as before.
 */
export async function sendHeld(queue: SaleQueue, kv: KV, local: OfflineSettings, ordinary: (body: Record<string, unknown>) => Promise<{ number: string }>): Promise<SendReport> {
  const server = loadServerOffline(kv)
  const eff = effectiveOffline(local, server)
  if (eff.enabled) {
    const id = deviceId(kv)
    return queue.drainSync(async (sales) => (await syncOfflineSales(id, sales.map(toSyncSale))).results)
  }
  const r = await queue.drain(ordinary)
  return { sent: r.sent, held: 0, failed: r.failed, stoppedOffline: r.stoppedOffline }
}
