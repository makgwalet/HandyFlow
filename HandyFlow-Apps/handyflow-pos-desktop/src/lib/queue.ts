import { isNetworkFailure } from './offline'

export interface QueuedSale {
  /** The sale's own id. Sent as `clientTransactionId`, so a send that is repeated can never make a second sale. */
  id: string
  /** The till's own slip number, printed on the offline slip. */
  number: string
  at: string
  total: number
  body: Record<string, unknown>
  /** HELD: the server has the sale and a manager must decide (it is no longer waiting on this till). */
  status: 'PENDING' | 'FAILED' | 'SENT' | 'HELD'
  error: string | null
  attempts: number
  /** The server's number once sent. */
  sentAs: string | null
  /** What the server said about it, when it said something worth showing (for example that stock was short). */
  note?: string | null
  /** The shift this till knew to be open when the sale was made, if it knew. Sent to the server's offline sync, never to the ordinary sale route. */
  shiftId?: string | null
}

export interface LogEntry { at: string; id: string; number: string; action: 'DISCARDED'; reason: string }

export interface KV { get(key: string): string | null; set(key: string, value: string): void }

export class MemoryKV implements KV {
  private m = new Map<string, string>()
  get(k: string) { return this.m.get(k) ?? null }
  set(k: string, v: string) { this.m.set(k, v) }
}

export const localKV: KV = {
  get: (k) => { try { return localStorage.getItem(k) } catch { return null } },
  set: (k, v) => { localStorage.setItem(k, v) },
}

const Q = 'hf-pos.queue', LOG = 'hf-pos.queue-log', CTR = 'hf-pos.slip-counter'
const KEEP_SENT = 50

export type Sender = (body: Record<string, unknown>) => Promise<{ number: string }>
export interface SyncAnswerLike { clientTransactionId: string; result: string; reason: string | null; transactionNumber: string | null }
/** Uploads a batch of queued sales and returns one answer per sale. A request with no answer rejects with a network failure. */
export type BatchSender = (sales: QueuedSale[]) => Promise<SyncAnswerLike[]>
const BATCH = 50

export class SaleQueue {
  constructor(private readonly kv: KV) {}

  list(): QueuedSale[] {
    try { const v = JSON.parse(this.kv.get(Q) ?? '[]'); return Array.isArray(v) ? v : [] } catch { return [] }
  }
  private save(items: QueuedSale[]): void { this.kv.set(Q, JSON.stringify(items)) }

  /** What is held and not yet accepted: pending and failed sales both count against the owner's limits. */
  held(): { count: number; value: number } {
    const h = this.list().filter((s) => s.status === 'PENDING' || s.status === 'FAILED')
    return { count: h.length, value: Math.round(h.reduce((a, s) => a + s.total, 0) * 100) / 100 }
  }

  /** The next slip number counter. Persisted before use, so a crash can never reuse a number. */
  nextCounter(): number {
    const n = (Number(this.kv.get(CTR)) || 0) + 1
    this.kv.set(CTR, String(n))
    return n
  }

  add(s: Omit<QueuedSale, 'status' | 'error' | 'attempts' | 'sentAs'>): QueuedSale {
    const have = this.list().find((x) => x.id === s.id)
    if (have) return have // the same sale tapped twice is still one sale
    const item: QueuedSale = { ...s, status: 'PENDING', error: null, attempts: 0, sentAs: null }
    this.save([...this.list(), item])
    return item
  }

  private patch(id: string, f: (s: QueuedSale) => QueuedSale): void { this.save(this.list().map((s) => (s.id === id ? f(s) : s))) }

  retry(id: string): void { this.patch(id, (s) => (s.status === 'FAILED' ? { ...s, status: 'PENDING', error: null } : s)) }

  /** Removes a failed sale from the queue. Needs a reason, and the removal is kept in a log so it can be reviewed. */
  discard(id: string, reason: string): boolean {
    const r = reason.trim()
    const item = this.list().find((s) => s.id === id)
    if (!item || item.status !== 'FAILED' || !r) return false
    this.save(this.list().filter((s) => s.id !== id))
    const log = this.log()
    log.push({ at: new Date().toISOString(), id, number: item.number, action: 'DISCARDED', reason: r })
    this.kv.set(LOG, JSON.stringify(log))
    return true
  }

  log(): LogEntry[] {
    try { const v = JSON.parse(this.kv.get(LOG) ?? '[]'); return Array.isArray(v) ? v : [] } catch { return [] }
  }

  /**
   * Sends pending sales one at a time, oldest first. A request with no answer (connection down) stops the run and leaves everything as it was.
   * An answer that refuses the sale marks only that sale FAILED, with the server's reason, and the run goes on. Returns what happened.
   */
  async drain(send: Sender): Promise<{ sent: number; failed: number; stoppedOffline: boolean }> {
    let sent = 0, failed = 0
    for (const item of this.list()) {
      if (item.status !== 'PENDING') continue
      try {
        const r = await send({ ...item.body, clientTransactionId: item.id })
        this.patch(item.id, (s) => ({ ...s, status: 'SENT', error: null, attempts: s.attempts + 1, sentAs: r.number }))
        sent++
      } catch (e) {
        if (isNetworkFailure(e)) { this.patch(item.id, (s) => ({ ...s, attempts: s.attempts + 1 })); this.trim(); return { sent, failed, stoppedOffline: true } }
        const msg = (e as { response?: { data?: { message?: string } } }).response?.data?.message || 'The server refused this sale'
        this.patch(item.id, (s) => ({ ...s, status: 'FAILED', error: msg, attempts: s.attempts + 1 }))
        failed++
      }
    }
    this.trim()
    return { sent, failed, stoppedOffline: false }
  }

  /**
   * Sends pending sales in batches through the server's offline sync. Each sale gets its own answer:
   * ACCEPTED and DUPLICATE are done (a repeat is never a second sale); EXCEPTION means the server holds it for a manager (HELD);
   * REJECTED, or no answer for a sale, marks only that sale FAILED with the reason. No answer at all (connection down) stops the run and changes nothing.
   */
  async drainSync(send: BatchSender): Promise<{ sent: number; held: number; failed: number; stoppedOffline: boolean }> {
    let sent = 0, held = 0, failed = 0
    const pending = this.list().filter((s) => s.status === 'PENDING')
    for (let i = 0; i < pending.length; i += BATCH) {
      const batch = pending.slice(i, i + BATCH)
      let answers: SyncAnswerLike[]
      try { answers = await send(batch) } catch (e) {
        if (isNetworkFailure(e)) { this.trim(); return { sent, held, failed, stoppedOffline: true } }
        const msg = (e as { response?: { data?: { message?: string } } }).response?.data?.message || 'The server refused this upload'
        for (const b of batch) { this.patch(b.id, (s) => ({ ...s, status: 'FAILED', error: msg, attempts: s.attempts + 1 })); failed++ }
        continue
      }
      const by = new Map(answers.map((a) => [a.clientTransactionId, a]))
      for (const b of batch) {
        const a = by.get(b.id)
        if (a && (a.result === 'ACCEPTED' || a.result === 'DUPLICATE')) {
          this.patch(b.id, (s) => ({ ...s, status: 'SENT', error: null, attempts: s.attempts + 1, sentAs: a.transactionNumber ?? s.sentAs, note: a.result === 'ACCEPTED' ? a.reason : s.note ?? null })); sent++
        } else if (a && a.result === 'EXCEPTION') {
          this.patch(b.id, (s) => ({ ...s, status: 'HELD', error: a.reason, attempts: s.attempts + 1 })); held++
        } else {
          this.patch(b.id, (s) => ({ ...s, status: 'FAILED', error: a?.reason || 'The server gave no answer for this sale', attempts: s.attempts + 1 })); failed++
        }
      }
    }
    this.trim()
    return { sent, held, failed, stoppedOffline: false }
  }

  /** Keeps only the latest sent sales, so the queue never grows without end. */
  private trim(): void {
    const items = this.list()
    const sent = items.filter((s) => s.status === 'SENT' || s.status === 'HELD')
    if (sent.length <= KEEP_SENT) return
    const drop = new Set(sent.slice(0, sent.length - KEEP_SENT).map((s) => s.id))
    this.save(items.filter((s) => !drop.has(s.id)))
  }
}
