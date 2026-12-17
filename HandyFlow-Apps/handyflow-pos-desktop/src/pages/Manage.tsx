import { useCallback, useEffect, useState } from 'react'
import { recentShifts, salesBy, stockList, summary, zReport, type SalesBy, type ShiftRow, type Summary, type ZReport } from '../api/pos'
import { errorText } from '../api/client'
import { rand } from '../lib/money'
import { defaultRange, filterStock, lowestFirst, rangeProblem, shortBy, type StockRow } from '../lib/manage'
import { methodLabel } from '../lib/payment'
import { ManageOffline } from './ManageOffline'

type Sub = 'summary' | 'z' | 'stock' | 'sales' | 'offline'
const SUBS: [Sub, string][] = [['summary', 'Today'], ['z', 'Z-report'], ['stock', 'Stock'], ['sales', 'Sales by'], ['offline', 'Offline']]

/** Management views. Most are read-only; the Offline view lets an administrator set the limits and register tills, and lets a manager record a decision on a held sale. */
export function Manage({ online }: { online: boolean }) {
  const [sub, setSub] = useState<Sub>('summary')
  return (
    <div className="panel card" style={{ margin: '2vh auto', maxWidth: 900 }}>
      <div className="pay" role="tablist" aria-label="Management" style={{ gridTemplateColumns: 'repeat(5, 1fr)' }}>
        {SUBS.map(([k, l]) => <button key={k} role="tab" aria-selected={sub === k} className={sub === k ? 'sel' : ''} onClick={() => setSub(k)}>{l}</button>)}
      </div>
      {!online && <div className="msg warn">Offline. These screens need the connection.</div>}
      {sub === 'summary' && <SummaryView online={online} />}
      {sub === 'z' && <ZView online={online} />}
      {sub === 'stock' && <StockView online={online} />}
      {sub === 'sales' && <SalesView online={online} />}
      {sub === 'offline' && <ManageOffline online={online} />}
    </div>
  )
}

function useLoad<T>(fn: () => Promise<T>, online: boolean) {
  const [data, setData] = useState<T | null>(null); const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  const run = useCallback(async () => { setBusy(true); setError(null); try { setData(await fn()) } catch (e) { setData(null); setError(errorText(e, 'Could not load this')) } finally { setBusy(false) } }, [fn])
  useEffect(() => { if (online) void run() }, [online, run])
  return { data, error, busy, run }
}

function Err({ error }: { error: string | null }) { return error ? <div className="msg bad" role="alert">{error}</div> : null }

function SummaryView({ online }: { online: boolean }) {
  const load = useCallback(() => summary(), [])
  const { data, error, busy, run } = useLoad<Summary>(load, online)
  return (
    <section aria-label="Today">
      <Err error={error} />
      {busy && !data && <p>Loading…</p>}
      {data && (
        <table><tbody>
          <tr><td>Sales today</td><td><b>{rand(data.salesToday)}</b> · {data.transactionsToday} sales</td></tr>
          <tr><td>Sales this month</td><td><b>{rand(data.salesThisMonth)}</b> · {data.transactionsThisMonth} sales</td></tr>
          <tr><td>Stock items</td><td>{data.totalStockItems}</td></tr>
          <tr><td>Below reorder level</td><td>{data.lowStockItems}</td></tr>
          <tr><td>Purchase orders waiting</td><td>{data.pendingOrders}</td></tr>
        </tbody></table>
      )}
      <button onClick={run} disabled={busy || !online}>Refresh</button>
    </section>
  )
}

function ZView({ online }: { online: boolean }) {
  const loadShifts = useCallback(() => recentShifts(), [])
  const shifts = useLoad<ShiftRow[]>(loadShifts, online)
  const [pick, setPick] = useState('')
  const [z, setZ] = useState<ZReport | null>(null); const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  async function show(id: string) {
    setPick(id); setZ(null); setError(null)
    if (!id) return
    setBusy(true)
    try { setZ(await zReport(id)) } catch (e) { setError(errorText(e, 'Could not load the Z-report')) } finally { setBusy(false) }
  }
  return (
    <section aria-label="Z-report">
      <Err error={shifts.error ?? error} />
      <label htmlFor="zs">Shift</label>
      <select id="zs" value={pick} onChange={(e) => void show(e.target.value)} disabled={!online}>
        <option value="">Choose a shift</option>
        {(shifts.data ?? []).map((s) => <option key={s.id} value={s.id}>{s.sessionNumber} · {s.status}{s.tillName ? ` · ${s.tillName}` : ''} · {new Date(s.openedAt).toLocaleDateString()}</option>)}
      </select>
      {busy && <p>Loading…</p>}
      {z && (
        <div aria-label="Z-report figures">
          <h3>{z.sessionNumber}{z.closedAt ? '' : ' (still open: figures so far)'}</h3>
          <table><tbody>
            <tr><td>Sales</td><td>{z.transactionCount}</td><td>{rand(z.netSales)}</td></tr>
            <tr><td>of which VAT</td><td></td><td>{rand(z.totalVat)}</td></tr>
            <tr><td>Discounts given</td><td></td><td>{rand(z.totalDiscount)}</td></tr>
            <tr><td>Refunds</td><td>{z.refundCount}</td><td>{rand(z.totalRefunds)}</td></tr>
            <tr><td>Opening float</td><td></td><td>{rand(z.openingFloat)}</td></tr>
            <tr><td>Cash expected</td><td></td><td>{z.expectedCash == null ? '–' : rand(z.expectedCash)}</td></tr>
            <tr><td>Cash counted</td><td></td><td>{z.closingFloat == null ? 'not counted yet' : rand(z.closingFloat)}</td></tr>
            <tr><td>Cash difference</td><td></td><td><b>{z.cashVariance == null ? '–' : rand(z.cashVariance)}</b></td></tr>
          </tbody></table>
          <h4>By payment method</h4>
          <table><tbody>{z.byPaymentMethod.map((p) => <tr key={p.paymentMethod}><td>{methodLabel(p.paymentMethod)}</td><td>{p.count}</td><td>{rand(p.totalAmount)}</td></tr>)}</tbody></table>
          {z.topItems.length > 0 && <><h4>Top items</h4>
            <table><tbody>{z.topItems.map((t) => <tr key={t.itemName}><td>{t.itemName}</td><td>{t.qtySold}</td><td>{rand(t.totalRevenue)}</td></tr>)}</tbody></table></>}
        </div>
      )}
    </section>
  )
}

function StockView({ online }: { online: boolean }) {
  const [low, setLow] = useState(false); const [text, setText] = useState('')
  const load = useCallback(() => stockList(low), [low])
  const { data, error, busy, run } = useLoad<StockRow[]>(load, online)
  const rows = low ? lowestFirst(filterStock(data ?? [], text)) : filterStock(data ?? [], text)
  return (
    <section aria-label="Stock">
      <Err error={error} />
      <div style={{ display: 'flex', gap: 8 }}>
        <input aria-label="Find stock" placeholder="Name, SKU or barcode" value={text} onChange={(e) => setText(e.target.value)} />
        <button aria-pressed={low} className={low ? 'sel' : ''} onClick={() => setLow(!low)}>Low stock only</button>
        <button onClick={run} disabled={busy || !online}>Refresh</button>
      </div>
      {busy && !data && <p>Loading…</p>}
      {data && rows.length === 0 && <p>Nothing matches.</p>}
      {rows.length > 0 && (
        <table><thead><tr><th>Item</th><th>On hand</th><th>Reorder at</th><th>Price</th></tr></thead>
          <tbody>{rows.map((r) => <tr key={r.id} className={shortBy(r) > 0 || r.lowStock ? 'low' : ''}>
            <td>{r.itemName}{r.sku ? ` (${r.sku})` : ''}</td><td>{r.qtyOnHand ?? '–'}{shortBy(r) > 0 ? ` (short ${shortBy(r)})` : ''}</td><td>{r.reorderLevel ?? '–'}</td><td>{r.sellingPrice == null ? '–' : rand(r.sellingPrice)}</td></tr>)}</tbody></table>
      )}
      <div style={{ fontSize: 13, color: 'var(--muted)' }}>View only. Counts, adjustments and receiving are done in the web back office.</div>
    </section>
  )
}

function SalesView({ online }: { online: boolean }) {
  const d = defaultRange()
  const [from, setFrom] = useState(d.from); const [to, setTo] = useState(d.to); const [by, setBy] = useState<'TILL' | 'CASHIER'>('TILL')
  const [data, setData] = useState<SalesBy | null>(null); const [error, setError] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  async function run() {
    const why = rangeProblem(from, to)
    if (why) { setError(why); return }
    setBusy(true); setError(null)
    try { setData(await salesBy(from, to, by)) } catch (e) { setData(null); setError(errorText(e, 'Could not load the report')) } finally { setBusy(false) }
  }
  return (
    <section aria-label="Sales by">
      <Err error={error} />
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 8 }}>
        <div><label htmlFor="sf">From</label><input id="sf" type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></div>
        <div><label htmlFor="st">To</label><input id="st" type="date" value={to} onChange={(e) => setTo(e.target.value)} /></div>
        <div><label htmlFor="sg">Group by</label><select id="sg" value={by} onChange={(e) => setBy(e.target.value as 'TILL' | 'CASHIER')}><option value="TILL">Till</option><option value="CASHIER">Cashier</option></select></div>
      </div>
      <button className="primary" style={{ marginTop: 8 }} onClick={run} disabled={busy || !online}>{busy ? 'Loading…' : 'Show report'}</button>
      {data && (
        <table><thead><tr><th>{by === 'TILL' ? 'Till' : 'Cashier'}</th><th>Sales</th><th>Refunds</th><th>Net</th></tr></thead>
          <tbody>
            {data.groups.map((g) => <tr key={g.key}><td>{g.label}</td><td>{g.salesCount} · {rand(g.salesTotal)}</td><td>{g.refundCount} · {rand(g.refundTotal)}</td><td>{rand(g.netTotal)}</td></tr>)}
            <tr><td><b>Total</b></td><td>{data.totals.salesCount} · {rand(data.totals.salesTotal)}</td><td>{data.totals.refundCount} · {rand(data.totals.refundTotal)}</td><td><b>{rand(data.totals.netTotal)}</b></td></tr>
          </tbody></table>
      )}
      <div style={{ fontSize: 13, color: 'var(--muted)' }}>Totals include VAT. Voided sales are left out. Days are South African time.</div>
    </section>
  )
}
