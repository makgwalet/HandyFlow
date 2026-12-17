import { useCallback, useEffect, useRef, useState } from 'react'
import { receipt, recentSales, refund, type TxnRow } from '../api/pos'
import { errorText } from '../api/client'
import { rand } from '../lib/money'
import { printSlip } from '../lib/printing'
import { newId } from '../lib/id'
import { useSettings } from '../store/settings'
import { useSession } from '../store/session'
import type { SlipData } from '../lib/slip'

/** Recent sales: reprint a slip, or refund (needs the refund right and a connection). */
export function Sales({ online }: { online: boolean }) {
  const settings = useSettings((s) => s.settings)
  const can = useSession((s) => s.can)
  const [rows, setRows] = useState<TxnRow[] | null>(null)
  const [open, setOpen] = useState<TxnRow | null>(null)
  const [qtys, setQtys] = useState<Record<string, string>>({}); const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null); const [note, setNote] = useState<string | null>(null); const [busy, setBusy] = useState(false)
  const key = useRef(newId())
  const canRefund = can('POS_MANAGE') || can('POS_REFUND')

  const load = useCallback(async () => { try { setRows(await recentSales()); setError(null) } catch (e) { setError(errorText(e)) } }, [])
  useEffect(() => { if (online) void load() }, [online, load])

  async function reprint(t: TxnRow) {
    setError(null); setNote(null)
    try {
      const r = await receipt(t.id)
      const slip: SlipData = { businessName: r.tenantName, address: r.tenantAddress, phone: r.tenantPhone, vatNumber: r.tenantVatNumber, number: r.transactionNumber, offline: false,
        at: new Date(r.createdAt), cashier: r.cashierName, lines: r.items.map((i) => ({ name: i.itemName, qty: i.qty, unitPrice: i.unitPrice, lineTotal: i.lineTotal })),
        subtotal: r.subtotal ?? null, vat: r.vatAmount ?? null, total: r.totalAmount, method: r.paymentMethod, tendered: r.amountTendered ?? null, change: r.changeGiven ?? null, reprint: true }
      const why = await printSlip(slip, settings)
      setNote(why ?? 'Reprinted.')
    } catch (e) { setError(errorText(e)) }
  }

  async function doRefund() {
    if (!open) return
    if (!reason.trim()) { setError('Say why the sale is being refunded'); return }
    const items = open.items.map((i) => ({ transactionItemId: i.id, qtyReturned: Number(qtys[i.id] ?? i.qty) }))
    if (items.some((i) => !Number.isFinite(i.qtyReturned) || i.qtyReturned < 0) || items.every((i) => i.qtyReturned === 0)) { setError('Enter how many of at least one item are coming back'); return }
    setBusy(true); setError(null)
    try {
      const r = await refund(settings.tillId, open.id, { reason: reason.trim(), items }, key.current)
      key.current = newId(); setNote(`Refund ${r.transactionNumber} done for ${rand(r.totalAmount)}`); setOpen(null); setReason(''); setQtys({}); void load()
    } catch (e) { setError(errorText(e)) } finally { setBusy(false) }
  }

  if (!online) return <div className="msg warn">Offline. Recent sales and refunds need the connection.</div>
  return (
    <div className="panel">
      <h2>Recent sales</h2>
      {error && <div className="msg bad" role="alert">{error}</div>}
      {note && <div className="msg ok" role="status">{note}</div>}
      <table>
        <thead><tr><th>Slip</th><th>Time</th><th>Paid by</th><th>Status</th><th className="n">Total</th><th /></tr></thead>
        <tbody>
          {(rows ?? []).map((t) => (
            <tr key={t.id}>
              <td>{t.transactionNumber}</td><td>{new Date(t.createdAt).toLocaleString('en-ZA')}</td><td>{t.paymentMethod}</td><td>{t.status}</td><td className="n">{rand(t.totalAmount)}</td>
              <td className="n"><button onClick={() => reprint(t)}>Reprint</button>{' '}
                {canRefund && t.status === 'COMPLETED' && <button className="danger" onClick={() => { setOpen(t); setQtys({}); setReason(''); setError(null) }}>Refund</button>}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {rows && rows.length === 0 && <p>No sales yet.</p>}
      {open && (
        <div role="dialog" aria-label={`Refund ${open.transactionNumber}`} className="panel" style={{ marginTop: 12, border: '2px solid var(--bad)' }}>
          <h3>Refund {open.transactionNumber}</h3>
          <p>Set how many of each item are coming back. The money goes back the way it was paid.</p>
          {open.items.map((i) => (
            <div key={i.id} style={{ display: 'grid', gridTemplateColumns: '1fr 120px', gap: 8, alignItems: 'center' }}>
              <span>{i.itemName} ({i.qty} sold)</span>
              <input aria-label={`Quantity returned of ${i.itemName}`} inputMode="decimal" value={qtys[i.id] ?? String(i.qty)} onChange={(e) => setQtys({ ...qtys, [i.id]: e.target.value })} />
            </div>
          ))}
          <label htmlFor="why">Reason</label><input id="why" value={reason} onChange={(e) => setReason(e.target.value)} />
          <div style={{ display: 'flex', gap: 8, marginTop: 12 }}>
            <button className="danger" disabled={busy} onClick={doRefund}>{busy ? 'Working…' : 'Refund'}</button>
            <button onClick={() => setOpen(null)}>Cancel</button>
          </div>
        </div>
      )}
    </div>
  )
}
