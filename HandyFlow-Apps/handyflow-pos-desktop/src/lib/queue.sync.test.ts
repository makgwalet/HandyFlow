import { describe, expect, it } from 'vitest'
import { MemoryKV, SaleQueue, type SyncAnswerLike } from './queue'

const add = (q: SaleQueue, id: string, total = 50) => q.add({ id, number: `N-${id}`, at: '2026-12-17T10:00:00Z', total, body: { items: [] } })
const ans = (id: string, result: string, reason: string | null = null, n: string | null = null): SyncAnswerLike => ({ clientTransactionId: id, result, reason, transactionNumber: n })
const down = () => Object.assign(new Error('Network Error'), { code: 'ERR_NETWORK' })

describe('drainSync', () => {
  it('marks accepted and duplicate sales sent, keeping a stock note', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a'); add(q, 'b')
    const r = await q.drainSync(async () => [ans('a', 'ACCEPTED', 'Saved, but stock was short.', 'POS-1'), ans('b', 'DUPLICATE', 'This sale was already received.', 'POS-2')])
    expect(r).toEqual({ sent: 2, held: 0, failed: 0, stoppedOffline: false })
    const [a, b] = q.list()
    expect(a).toMatchObject({ status: 'SENT', sentAs: 'POS-1', note: 'Saved, but stock was short.' })
    expect(b).toMatchObject({ status: 'SENT', sentAs: 'POS-2' })
    expect(b.note ?? null).toBeNull()
  })
  it('holds an exception for a manager and stops counting it against the till\'s limits', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a', 80)
    const r = await q.drainSync(async () => [ans('a', 'EXCEPTION', 'The price is not the current price.')])
    expect(r.held).toBe(1)
    expect(q.list()[0]).toMatchObject({ status: 'HELD', error: 'The price is not the current price.' })
    expect(q.held()).toEqual({ count: 0, value: 0 })
  })
  it('marks a refused sale failed with the reason, and it can be tried again', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a')
    await q.drainSync(async () => [ans('a', 'REJECTED', 'This till is not registered.')])
    expect(q.list()[0]).toMatchObject({ status: 'FAILED', error: 'This till is not registered.' })
    expect(q.held().count).toBe(1)
    q.retry('a'); expect(q.list()[0].status).toBe('PENDING')
  })
  it('a sale the server did not answer for is failed, not lost or called sent', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a'); add(q, 'b')
    const r = await q.drainSync(async () => [ans('a', 'ACCEPTED', null, 'POS-1')])
    expect(r).toMatchObject({ sent: 1, failed: 1 })
    expect(q.list()[1]).toMatchObject({ status: 'FAILED' })
  })
  it('no answer at all stops the run and changes nothing', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a')
    const r = await q.drainSync(async () => { throw down() })
    expect(r.stoppedOffline).toBe(true); expect(q.list()[0]).toMatchObject({ status: 'PENDING', attempts: 0 })
  })
  it('an answered refusal of the whole upload fails the batch with the server\'s words', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a')
    const r = await q.drainSync(async () => { throw { response: { status: 403, data: { message: 'No right to sell' } } } })
    expect(r.failed).toBe(1); expect(q.list()[0]).toMatchObject({ status: 'FAILED', error: 'No right to sell' })
  })
  it('sends in batches of 50 and never sends a sale twice in one run', async () => {
    const q = new SaleQueue(new MemoryKV()); for (let i = 0; i < 120; i++) add(q, `s${i}`)
    const sizes: number[] = []
    await q.drainSync(async (b) => { sizes.push(b.length); return b.map((x) => ans(x.id, 'ACCEPTED', null, `P-${x.id}`)) })
    expect(sizes).toEqual([50, 50, 20])
  })
  it('leaves sent and failed sales out of a later run', async () => {
    const q = new SaleQueue(new MemoryKV()); add(q, 'a'); add(q, 'b')
    await q.drainSync(async () => [ans('a', 'ACCEPTED', null, 'P1'), ans('b', 'REJECTED', 'no')])
    const seen: string[] = []
    await q.drainSync(async (b) => { seen.push(...b.map((x) => x.id)); return [] })
    expect(seen).toEqual([])
  })
})
