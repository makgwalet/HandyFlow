import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../api/pos', () => ({ downloadPrices: vi.fn(), offlineSettings: vi.fn(), offlineSnapshot: vi.fn(), syncOfflineSales: vi.fn() }))
import * as api from '../api/pos'
import { refreshOfflineServer, refreshPriceList, sendHeld } from './offlineSync'
import { saveServerOffline, loadServerOffline } from './offlineServer'
import { savePrices } from './snapshot'
import { MemoryKV, SaleQueue } from './queue'
import type { OfflineSettings } from './offline'

const m = api as unknown as Record<string, ReturnType<typeof vi.fn>>
const srv = { enabled: true, ready: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, priceTolerancePct: null, maxClockSkewMinutes: null }
const local: OfflineSettings = { enabled: true, maxSaleValue: null, maxTotalValue: null, maxSales: null, maxSnapshotAgeHours: null, deviceCode: 'TILL1' }
const down = () => Object.assign(new Error('Network Error'), { code: 'ERR_NETWORK' })
const snap = (o = {}) => ({ version: 'v2', generatedAt: '2026-12-17T09:00:00Z', pricesIncludeVat: true, maxSnapshotAgeHours: 48, itemCount: 1, skipped: 0, unchanged: false,
  items: [{ catalogueItemId: 'i1', itemName: 'Mug', sku: null, barcode: null, sellingPrice: 10, vatRate: 15, qtyOnHand: 3 }], ...o })
beforeEach(() => Object.values(m).forEach((f) => f.mockReset()))

describe('refreshOfflineServer', () => {
  it('keeps the answer', async () => {
    const kv = new MemoryKV(); m.offlineSettings.mockResolvedValue(srv)
    expect((await refreshOfflineServer(kv))?.maxSales).toBe(10)
  })
  it('keeps the last answer when the server cannot be reached or refuses', async () => {
    const kv = new MemoryKV(); saveServerOffline(kv, srv)
    m.offlineSettings.mockRejectedValue(down()); expect((await refreshOfflineServer(kv))?.ready).toBe(true)
    m.offlineSettings.mockRejectedValue({ response: { status: 403 } }); expect((await refreshOfflineServer(kv))?.ready).toBe(true)
  })
})

describe('refreshPriceList', () => {
  it('uses the server snapshot when offline selling is ready, asking only for changes since the held version', async () => {
    const kv = new MemoryKV(); savePrices(kv, { at: '2026-12-16T08:00:00Z', pricesIncludeVat: true, items: [], skipped: 0, version: 'v1' })
    m.offlineSnapshot.mockResolvedValue(snap())
    const l = await refreshPriceList(kv, { ...srv, at: 'x' }, new Date('2026-12-17T10:00:00Z'))
    expect(m.offlineSnapshot).toHaveBeenCalledWith('v1'); expect(m.downloadPrices).not.toHaveBeenCalled()
    expect(l).toMatchObject({ version: 'v2', at: '2026-12-17T10:00:00.000Z' }); expect(l.items).toHaveLength(1)
  })
  it('an unchanged snapshot only renews the download time', async () => {
    const kv = new MemoryKV(); savePrices(kv, { at: '2026-12-16T08:00:00Z', pricesIncludeVat: true, items: [{ catalogueItemId: 'i9', itemName: 'Keep', sku: null, barcode: null, sellingPrice: 1, vatRate: 15, qtyOnHand: 1 }], skipped: 0, version: 'v1' })
    m.offlineSnapshot.mockResolvedValue({ ...snap({ unchanged: true, items: [], version: 'v1' }) })
    const l = await refreshPriceList(kv, { ...srv, at: 'x' }, new Date('2026-12-17T10:00:00Z'))
    expect(l.items[0].itemName).toBe('Keep'); expect(l.at).toBe('2026-12-17T10:00:00.000Z')
  })
  it('uses the ordinary download when the server has offline selling off', async () => {
    const kv = new MemoryKV(); m.downloadPrices.mockResolvedValue({ items: [], pricesIncludeVat: false, skipped: 2 })
    const l = await refreshPriceList(kv, { ...srv, ready: false, at: 'x' })
    expect(m.offlineSnapshot).not.toHaveBeenCalled(); expect(l).toMatchObject({ pricesIncludeVat: false, skipped: 2 })
  })
  it('falls back to the ordinary download when the snapshot is refused, and surfaces a dropped connection', async () => {
    const kv = new MemoryKV(); m.offlineSnapshot.mockRejectedValue({ response: { status: 403 } }); m.downloadPrices.mockResolvedValue({ items: [], pricesIncludeVat: true, skipped: 0 })
    await refreshPriceList(kv, { ...srv, at: 'x' }); expect(m.downloadPrices).toHaveBeenCalled()
    m.offlineSnapshot.mockRejectedValue(down()); m.downloadPrices.mockClear()
    await expect(refreshPriceList(kv, { ...srv, at: 'x' })).rejects.toBeTruthy(); expect(m.downloadPrices).not.toHaveBeenCalled()
  })
})

describe('sendHeld', () => {
  const add = (q: SaleQueue) => q.add({ id: 'sale-0001-abcd', number: 'OFF-T1-000001', at: '2026-12-17T10:00:00Z', total: 10, body: { items: [], paymentMethod: 'CASH', amountTendered: 10 } })
  it('sends through the offline sync with this till\'s id when offline selling is on', async () => {
    const kv = new MemoryKV(), q = new SaleQueue(kv); add(q); saveServerOffline(kv, srv)
    m.syncOfflineSales.mockResolvedValue({ results: [{ clientTransactionId: 'sale-0001-abcd', result: 'ACCEPTED', reason: null, saleId: 's', transactionNumber: 'POS-9' }] })
    const ordinary = vi.fn()
    const r = await sendHeld(q, kv, local, ordinary)
    expect(r.sent).toBe(1); expect(ordinary).not.toHaveBeenCalled()
    expect(m.syncOfflineSales.mock.calls[0][0]).toMatch(/^till-/); expect(m.syncOfflineSales.mock.calls[0][1][0].clientTransactionId).toBe('sale-0001-abcd')
  })
  it('sends each sale the ordinary way when offline selling is off', async () => {
    const kv = new MemoryKV(), q = new SaleQueue(kv); add(q)
    const ordinary = vi.fn().mockResolvedValue({ number: 'POS-5' })
    const r = await sendHeld(q, kv, { ...local, enabled: false }, ordinary)
    expect(r.sent).toBe(1); expect(m.syncOfflineSales).not.toHaveBeenCalled(); expect(loadServerOffline(kv)).toBeNull()
  })
})
