import { describe, expect, it } from 'vitest'
import { OFFLINE_OFF, isNetworkFailure, localSlipNumber, offlineSaleProblem, offlineSetupProblem, type OfflineSale, type OfflineSettings } from './offline'
import { MemoryKV, SaleQueue } from './queue'

const on: OfflineSettings = { enabled: true, maxSaleValue: 500, maxTotalValue: 2000, maxSales: 10, maxSnapshotAgeHours: 48, deviceCode: 'TILL1' }
const cash: OfflineSale = { method: 'CASH', total: 100, hasCustomer: false, hasDiscount: false, hasCustomPrice: false }
const now = new Date('2026-12-17T12:00:00Z'), fresh = new Date('2026-12-17T08:00:00Z')

describe('offline rules', () => {
  it('stays off until every limit is set', () => {
    expect(offlineSetupProblem(OFFLINE_OFF)).toMatch(/switched off/)
    expect(offlineSetupProblem({ ...on, maxSales: null })).toMatch(/not set all/)
    expect(offlineSetupProblem({ ...on, maxSaleValue: 0 })).toMatch(/not set all/)
    expect(offlineSetupProblem({ ...on, deviceCode: 'x' })).toMatch(/short code/)
    expect(offlineSetupProblem(on)).toBeNull()
  })
  it('allows a plain cash sale within the limits', () => { expect(offlineSaleProblem(on, cash, fresh, now, { count: 0, value: 0 })).toBeNull() })
  it('refuses anything but cash, a customer, a discount, a changed price', () => {
    const p = (o: Partial<OfflineSale>) => offlineSaleProblem(on, { ...cash, ...o }, fresh, now, { count: 0, value: 0 })
    expect(p({ method: 'CARD' })).toMatch(/Only cash/); expect(p({ method: 'ACCOUNT' })).toMatch(/Only cash/)
    expect(p({ hasCustomer: true })).toMatch(/customer/); expect(p({ hasDiscount: true })).toMatch(/Discounts/); expect(p({ hasCustomPrice: true })).toMatch(/price/)
  })
  it('refuses when the prices were never downloaded or are too old', () => {
    expect(offlineSaleProblem(on, cash, null, now, { count: 0, value: 0 })).toMatch(/never been downloaded/)
    expect(offlineSaleProblem(on, cash, new Date('2026-12-10T12:00:00Z'), now, { count: 0, value: 0 })).toMatch(/too old/)
  })
  it('refuses past each limit', () => {
    expect(offlineSaleProblem(on, { ...cash, total: 501 }, fresh, now, { count: 0, value: 0 })).toMatch(/one sale/)
    expect(offlineSaleProblem(on, cash, fresh, now, { count: 10, value: 0 })).toMatch(/limit of unsent sales/)
    expect(offlineSaleProblem(on, cash, fresh, now, { count: 1, value: 1950 })).toMatch(/limit of unsent value/)
    expect(offlineSaleProblem(on, cash, fresh, now, { count: 9, value: 1900 })).toBeNull()
  })
  it('tells a dropped connection from a refusal', () => {
    expect(isNetworkFailure({ message: 'Network Error' })).toBe(true)
    expect(isNetworkFailure({ response: { status: 422 } })).toBe(false)
  })
  it('numbers offline slips per till', () => { expect(localSlipNumber('till1', 7)).toBe('OFF-TILL1-000007') })
})

function sale(id: string, total = 50) { return { id, number: 'OFF-T-' + id, at: '2026-12-17T10:00:00Z', total, body: { items: [], paymentMethod: 'CASH' } } }

describe('sale queue', () => {
  it('keeps one entry when the same sale id is added twice', () => {
    const q = new SaleQueue(new MemoryKV()); q.add(sale('aaaaaaaa1')); q.add(sale('aaaaaaaa1'))
    expect(q.list()).toHaveLength(1); expect(q.held().count).toBe(1)
  })
  it('sends in order with the sale id, and marks them sent', async () => {
    const q = new SaleQueue(new MemoryKV()); q.add(sale('aaaaaaaa1')); q.add(sale('aaaaaaaa2'))
    const seen: unknown[] = []
    const r = await q.drain(async (b) => { seen.push(b.clientTransactionId); return { number: 'POS-' + seen.length } })
    expect(r).toEqual({ sent: 2, failed: 0, stoppedOffline: false }); expect(seen).toEqual(['aaaaaaaa1', 'aaaaaaaa2'])
    expect(q.list().map((s) => s.sentAs)).toEqual(['POS-1', 'POS-2']); expect(q.held()).toEqual({ count: 0, value: 0 })
  })
  it('stops at a dropped connection and keeps everything pending', async () => {
    const q = new SaleQueue(new MemoryKV()); q.add(sale('aaaaaaaa1')); q.add(sale('aaaaaaaa2'))
    let calls = 0
    const r = await q.drain(async () => { calls++; throw { message: 'Network Error' } })
    expect(r.stoppedOffline).toBe(true); expect(calls).toBe(1)
    expect(q.list().map((s) => s.status)).toEqual(['PENDING', 'PENDING']); expect(q.list()[0].attempts).toBe(1)
  })
  it('marks only a refused sale failed, with the reason, and carries on', async () => {
    const q = new SaleQueue(new MemoryKV()); q.add(sale('aaaaaaaa1')); q.add(sale('aaaaaaaa2'))
    let n = 0
    const r = await q.drain(async () => { if (n++ === 0) throw { response: { data: { message: 'Insufficient stock' } } }; return { number: 'POS-9' } })
    expect(r).toEqual({ sent: 1, failed: 1, stoppedOffline: false })
    expect(q.list()[0]).toMatchObject({ status: 'FAILED', error: 'Insufficient stock' }); expect(q.list()[1].status).toBe('SENT')
    expect(q.held()).toEqual({ count: 1, value: 50 })
  })
  it('lets a failed sale be retried, and discarded only with a reason, which is logged', () => {
    const q = new SaleQueue(new MemoryKV()); q.add(sale('aaaaaaaa1'))
    expect(q.discard('aaaaaaaa1', 'x')).toBe(false)   // pending, not failed
    ;(q as any).patch('aaaaaaaa1', (s: any) => ({ ...s, status: 'FAILED', error: 'no' }))
    expect(q.discard('aaaaaaaa1', '  ')).toBe(false)
    q.retry('aaaaaaaa1'); expect(q.list()[0].status).toBe('PENDING')
    ;(q as any).patch('aaaaaaaa1', (s: any) => ({ ...s, status: 'FAILED' }))
    expect(q.discard('aaaaaaaa1', 'Customer left, counted by hand')).toBe(true)
    expect(q.list()).toHaveLength(0); expect(q.log()[0]).toMatchObject({ id: 'aaaaaaaa1', reason: 'Customer left, counted by hand' })
  })
  it('never reuses a slip number and survives a restart', () => {
    const kv = new MemoryKV(); const a = new SaleQueue(kv); a.add(sale('aaaaaaaa1'))
    expect([a.nextCounter(), a.nextCounter()]).toEqual([1, 2])
    const b = new SaleQueue(kv); expect(b.nextCounter()).toBe(3); expect(b.list()).toHaveLength(1)
  })
  it('keeps only the latest 50 sent sales', async () => {
    const q = new SaleQueue(new MemoryKV())
    for (let i = 0; i < 55; i++) q.add(sale('id' + String(i).padStart(6, '0')))
    await q.drain(async () => ({ number: 'P' }))
    expect(q.list()).toHaveLength(50); expect(q.list()[0].id).toBe('id000005')
  })
})
