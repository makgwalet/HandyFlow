import { describe, expect, it } from 'vitest'
import { OFFLINE_OFF, type OfflineSettings } from './offline'
import { effectiveOffline, loadServerOffline, priceListFromSnapshot, saveServerOffline, stockHint, toSyncSale } from './offlineServer'
import { MemoryKV, type QueuedSale } from './queue'

const local: OfflineSettings = { enabled: true, maxSaleValue: 9999, maxTotalValue: 99999, maxSales: 99, maxSnapshotAgeHours: 999, deviceCode: 'TILL1' }
const server = { enabled: true, ready: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, priceTolerancePct: null, maxClockSkewMinutes: null }

describe('effectiveOffline', () => {
  it('leaves the till\'s own settings alone until the server has been asked', () => { expect(effectiveOffline(local, null)).toBe(local) })
  it('takes the limits from the server, never more generous than the server', () => {
    const e = effectiveOffline(local, server)
    expect(e).toMatchObject({ enabled: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, deviceCode: 'TILL1' })
  })
  it('is off when the server has it off or not ready, or when this till switched it off', () => {
    expect(effectiveOffline(local, { ...server, enabled: false }).enabled).toBe(false)
    expect(effectiveOffline(local, { ...server, ready: false }).enabled).toBe(false)
    expect(effectiveOffline({ ...local, enabled: false }, server).enabled).toBe(false)
    expect(effectiveOffline(OFFLINE_OFF, server).enabled).toBe(false)
  })
})

describe('server cache', () => {
  it('keeps what the server said and ignores rubbish', () => {
    const kv = new MemoryKV()
    expect(loadServerOffline(kv)).toBeNull()
    saveServerOffline(kv, server, new Date('2026-12-17T10:00:00Z'))
    expect(loadServerOffline(kv)).toMatchObject({ ready: true, maxSales: 10, at: '2026-12-17T10:00:00.000Z' })
    kv.set('hf-pos.offline-server', '{oops'); expect(loadServerOffline(kv)).toBeNull()
  })
})

describe('priceListFromSnapshot', () => {
  const answer = { version: 'abc123', generatedAt: '2026-12-17T09:00:00Z', pricesIncludeVat: true, maxSnapshotAgeHours: 48, itemCount: 3, skipped: 1, unchanged: false,
    items: [
      { catalogueItemId: 'i1', itemName: 'Mug', sku: 'M1', barcode: '600', sellingPrice: '49.90', vatRate: '15', qtyOnHand: '7' },
      { catalogueItemId: 'i2', itemName: 'Cup', sku: null, barcode: null, sellingPrice: 10, vatRate: 0, qtyOnHand: null },
      { catalogueItemId: 'i3', itemName: 'Odd', sku: null, barcode: null, sellingPrice: 'x', vatRate: 15, qtyOnHand: 1 },
    ] }
  it('turns the answer into the till\'s list, with download time and version', () => {
    const l = priceListFromSnapshot(answer, new Date('2026-12-17T10:00:00Z'))
    expect(l.items).toHaveLength(2)
    expect(l.items[0]).toMatchObject({ itemName: 'Mug', sellingPrice: 49.9, vatRate: 15, qtyOnHand: 7 })
    expect(l.items[1].qtyOnHand).toBeNull()
    expect(l).toMatchObject({ at: '2026-12-17T10:00:00.000Z', version: 'abc123', serverAt: '2026-12-17T09:00:00Z', pricesIncludeVat: true })
  })
  it('counts an item with no usable price as skipped, on top of the server\'s own count', () => { expect(priceListFromSnapshot(answer, new Date()).skipped).toBe(2) })
})

describe('stockHint', () => {
  it('says nothing online, or when stock is unknown', () => {
    expect(stockHint({ qtyOnHand: 5 }, 1, false, null)).toBeNull()
    expect(stockHint({ qtyOnHand: null }, 1, true, null)).toBeNull()
  })
  it('shows the last known stock offline and warns when the cart is more than that', () => {
    expect(stockHint({ qtyOnHand: 5 }, 2, true, '2026-12-17T10:00:00Z')).toMatch(/^Stock 5 at /)
    expect(stockHint({ qtyOnHand: 1 }, 3, true, '2026-12-17T10:00:00Z')).toMatch(/^Stock may be short: 1 at /)
  })
})

describe('toSyncSale', () => {
  const q: QueuedSale = { id: 'sale-0001-abcd', number: 'OFF-T1-000001', at: '2026-12-17T10:15:00.000Z', total: 99.8, status: 'PENDING', error: null, attempts: 0, sentAs: null,
    body: { items: [{ catalogueItemId: 'i1', itemName: 'Mug', qty: 2, unitPrice: 49.9, discountPct: 0 }], paymentMethod: 'CASH', amountTendered: 100, customerId: 'c1', paymentRef: 'secret', splitPayments: [{ x: 1 }] } }
  it('sends items, prices and cash only', () => {
    const s = toSyncSale(q)
    expect(s).toMatchObject({ clientTransactionId: 'sale-0001-abcd', localNumber: 'OFF-T1-000001', soldAt: q.at, paymentMethod: 'CASH', amountTendered: 100, customerId: null, hasSplit: false, cashSessionId: null })
    expect(s.items).toEqual([{ catalogueItemId: 'i1', itemName: 'Mug', qty: 2, unitPrice: 49.9, discountPct: 0 }])
    expect(JSON.stringify(s)).not.toContain('secret')
  })
})
