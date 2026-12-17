import { describe, expect, it } from 'vitest'
import { loadShift, saveShift } from './shift'
import { MemoryKV, SaleQueue } from './queue'
import { toSyncSale } from './offlineServer'

describe('shift memory', () => {
  it('keeps the open shift, forgets it when none is open, and ignores rubbish', () => {
    const kv = new MemoryKV()
    expect(loadShift(kv)).toBeNull()
    saveShift(kv, 'sess1'); expect(loadShift(kv)).toBe('sess1')
    saveShift(kv, null); expect(loadShift(kv)).toBeNull()
    kv.set('hf-pos.shift', '{oops'); expect(loadShift(kv)).toBeNull()
    kv.set('hf-pos.shift', '{"id":5}'); expect(loadShift(kv)).toBeNull()
  })
  it('goes to the offline sync as the sale\'s shift, and as nothing when unknown', () => {
    const q = new SaleQueue(new MemoryKV())
    const base = { number: 'N', at: '2026-12-17T10:00:00Z', total: 5, body: { items: [], paymentMethod: 'CASH' } }
    const a = q.add({ ...base, id: 'sale-a-0001', shiftId: 'sess1' }), b = q.add({ ...base, id: 'sale-b-0001' })
    expect(toSyncSale(a).cashSessionId).toBe('sess1'); expect(toSyncSale(b).cashSessionId).toBeNull()
  })
  it('is never part of the body that the ordinary sale route would get', async () => {
    const q = new SaleQueue(new MemoryKV())
    q.add({ id: 'sale-a-0001', number: 'N', at: 'x', total: 5, body: { items: [] }, shiftId: 'sess1' })
    const sent: Record<string, unknown>[] = []
    await q.drain(async (b) => { sent.push(b); return { number: 'P' } })
    expect(JSON.stringify(sent[0])).not.toContain('sess1'); expect(sent[0]).not.toHaveProperty('cashSessionId')
  })
})
