import { isNetworkFailure } from './offline'

export interface QueuedSale {
  /** The sale's own id. Sent as `clientTransactionId`, so a send that is repeated can never make a second sale. */
  id: string
  /** The till's own slip number, printed on the offline slip. */
  number: string
  at: string
  total: number
  body: Record<string, unknown>
  status: 'PENDING' | 'FAILED' | 'SENT'
  error: string | null
  attempts: number
  /** The server's number once sent. */
  sentAs: string | null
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

export class SaleQueue {
  constructor(private readonly kv: KV) {}

  list(): QueuedSale[] {
    try { const v = JSON.parse(this.kv.get(Q) ?? '[]'); return Array.isArray(v) ? v : [] } catch { return [] }
  }
  private save(items: QueuedSale[]): void { this.kv.set(Q, JSON.stringify(items)) }

  /** What is held and not yet accepted: pending and failed sales both count against the owner's limits. */
  held(): { count: number; value: number } {
    const h = this.list().filter((s) => s.status !== 'SENT')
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

  /** Keeps only the latest sent sales, so the queue never grows without end. */
  private trim(): void {
    const items = this.list()
    const sent = items.filter((s) => s.status === 'SENT')
    if (sent.length <= KEEP_SENT) return
    const drop = new Set(sent.slice(0, sent.length - KEEP_SENT).map((s) => s.id))
    this.save(items.filter((s) => !drop.has(s.id)))
  }
}
