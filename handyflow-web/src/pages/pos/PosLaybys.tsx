// POS-9b: layby. List, start, take a payment, hand over (collect), cancel. Needs layby switched on in the settings below the list (administrators).

import { useCallback, useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission, usePermissions } from "../../hooks/usePermission"
import { money } from "./posSalesReport.logic"
import PosCustomerPicker from "./PosCustomerPicker"
import type { CustomerPick } from "./posCustomer"

interface Row { id: string; number: string; customerName: string; status: string; total: number; paid: number; balance: number; dueDate: string; overdue: boolean }
interface Line { name: string; qty: number; unitPrice: number; lineTotal: number }
interface Payment { kind: string; method: string; amount: number; reference?: string | null; at: string; by?: string | null }
interface Detail { row: Row; notes?: string | null; lines: Line[]; payments: Payment[]; saleTransactionId?: string | null; cancelFee?: number | null; refundAmount?: number | null; cancelReason?: string | null }
interface Settings { enabled: boolean; cancelFeePct: number; cancelFeeMin: number; maxMonths: number; minDepositPct: number }
interface CatItem { id: string; name: string; sellingPrice?: number }

const msg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
const unwrap = <T,>(r: { data?: { data?: T } | T }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const th = { textAlign: "left" as const, padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)" }
const td = { padding: "6px 8px", fontSize: 13 }

export default function PosLaybys() {
  const canSell = usePermissions(["POS_SELL", "POS_MANAGE", "POS_ADMIN"])
  const canManage = usePermissions(["POS_MANAGE", "POS_ADMIN"])
  const isAdmin = usePermission("POS_ADMIN")
  const [settings, setSettings] = useState<Settings | null>(null)
  const [rows, setRows] = useState<Row[]>([])
  const [status, setStatus] = useState("ACTIVE")
  const [open, setOpen] = useState<Detail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [starting, setStarting] = useState(false)

  const load = useCallback(async () => {
    try {
      const [s, l] = await Promise.all([apiClient.get("/api/v1/pos/laybys/settings"), apiClient.get("/api/v1/pos/laybys", { params: { status } })])
      setSettings(unwrap<Settings>(s)); setRows(unwrap<Row[]>(l) ?? [])
    } catch (e) { setError(msg(e, "Laybys could not be loaded.")) }
  }, [status])
  useEffect(() => { void load() }, [load])

  const show = async (id: string) => {
    setError(null); setNotice(null)
    try { setOpen(unwrap<Detail>(await apiClient.get(`/api/v1/pos/laybys/${id}`))) } catch (e) { setError(msg(e, "Could not open the layby.")) }
  }
  const act = async (path: string, body: unknown, done: string) => {
    setError(null); setNotice(null)
    try {
      const d = unwrap<Detail>(await apiClient.post(path, body ?? {}))
      setOpen(d); setNotice(done); void load()
    } catch (e) { setError(msg(e, "That did not work.")) }
  }

  if (!canSell) return <div>You do not have access to laybys.</div>
  return (
    <div style={{ maxWidth: 900 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Laybys</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        The goods come out of stock when a layby starts. The sale, with its VAT and tax invoice, is made when the customer collects. Deposits are not in the ledger until then.
      </p>
      {settings && !settings.enabled && <div role="status" style={{ marginBottom: 8 }}>Layby is switched off for this business.{isAdmin ? " Turn it on below." : " A POS administrator can turn it on."}</div>}
      {error && <div role="alert" style={{ color: "#b00020", marginBottom: 8 }}>{error}</div>}
      {notice && <div role="status" style={{ color: "#2e7d32", marginBottom: 8 }}>{notice}</div>}
      <div style={{ display: "flex", gap: 8, marginBottom: 8, alignItems: "center" }}>
        <label style={{ fontSize: 12 }}>Show{" "}
          <select aria-label="Layby status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="ACTIVE">Active</option><option value="COMPLETED">Collected</option><option value="CANCELLED">Cancelled</option>
          </select>
        </label>
        {settings?.enabled && <button type="button" onClick={() => setStarting(!starting)}>{starting ? "Close" : "Start a layby"}</button>}
      </div>
      {starting && settings && <StartLayby settings={settings} onDone={(d) => { setStarting(false); setOpen(d); setNotice("Layby started"); void load() }} onError={setError} />}
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={th}>Number</th><th style={th}>Customer</th><th style={th}>Total</th><th style={th}>Paid</th><th style={th}>Owing</th><th style={th}>Due</th><th style={th} /></tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.id} style={r.overdue ? { background: "rgba(176,0,32,0.06)" } : undefined}>
              <td style={td}>{r.number}</td><td style={td}>{r.customerName}</td><td style={td}>{money(r.total)}</td><td style={td}>{money(r.paid)}</td>
              <td style={td}>{money(r.balance)}</td><td style={td}>{r.dueDate}{r.overdue ? " (overdue)" : ""}</td>
              <td style={td}><button type="button" onClick={() => show(r.id)} aria-label={`Open ${r.number}`}>Open</button></td>
            </tr>
          ))}
          {rows.length === 0 && <tr><td style={td} colSpan={7}>No laybys here.</td></tr>}
        </tbody>
      </table>
      {open && <LaybyDetail d={open} canManage={canManage} onClose={() => setOpen(null)} act={act} />}
      {isAdmin && settings && <LaybySettings s={settings} onSaved={(s) => { setSettings(s); setNotice("Layby settings saved") }} onError={setError} />}
    </div>
  )
}

function LaybyDetail({ d, canManage, onClose, act }: { d: Detail; canManage: boolean; onClose: () => void; act: (p: string, b: unknown, done: string) => void }) {
  const [amount, setAmount] = useState("")
  const [method, setMethod] = useState("CASH")
  const [ref, setRef] = useState("")
  const [reason, setReason] = useState("")
  const [refundMethod, setRefundMethod] = useState("CASH")
  const [refundRef, setRefundRef] = useState("")
  const r = d.row
  const base = `/api/v1/pos/laybys/${r.id}`
  const active = r.status === "ACTIVE"
  return (
    <div role="dialog" aria-label={`Layby ${r.number}`} style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginTop: 12, fontSize: 12 }}>
      <div style={{ display: "flex", justifyContent: "space-between" }}>
        <strong>{r.number} · {r.customerName} · {r.status}</strong>
        <button type="button" onClick={onClose} aria-label="Close layby">Close</button>
      </div>
      <div>Total {money(r.total)} · paid {money(r.paid)} · owing {money(r.balance)} · due {r.dueDate}</div>
      <ul>{d.lines.map((l, i) => <li key={i}>{l.qty} × {l.name} @ {money(l.unitPrice)} = {money(l.lineTotal)}</li>)}</ul>
      <div>Payments</div>
      <ul>{d.payments.map((p, i) => <li key={i}>{p.kind === "REFUND" ? "Refund" : "Payment"} {money(p.amount)} by {p.method}{p.reference ? ` (${p.reference})` : ""} · {new Date(p.at).toLocaleDateString()}</li>)}</ul>
      {r.status === "CANCELLED" && <div>Cancelled: {d.cancelReason}. Fee kept {money(d.cancelFee ?? 0)}, refunded {money(d.refundAmount ?? 0)}.</div>}
      {r.status === "COMPLETED" && <div>Collected. The sale is in Transactions.</div>}
      {active && r.balance > 0 && (
        <div style={{ display: "flex", gap: 6, marginTop: 8, flexWrap: "wrap" }}>
          <input aria-label="Payment amount" inputMode="decimal" placeholder="Amount" value={amount} onChange={(e) => setAmount(e.target.value)} />
          <select aria-label="Payment method" value={method} onChange={(e) => setMethod(e.target.value)}><option>CASH</option><option>CARD</option><option>EFT</option></select>
          {method !== "CASH" && <input aria-label="Payment reference" placeholder="Approval or reference" value={ref} onChange={(e) => setRef(e.target.value)} />}
          <button type="button" onClick={() => act(`${base}/payments`, { amount: Number(amount), method, reference: ref || null }, "Payment recorded")}>Take payment</button>
        </div>
      )}
      {active && r.balance <= 0 && <div style={{ marginTop: 8 }}><button type="button" onClick={() => act(`${base}/collect`, {}, "Layby collected")}>Hand over (collect)</button></div>}
      {active && canManage && (
        <div style={{ display: "flex", gap: 6, marginTop: 8, flexWrap: "wrap" }}>
          <input aria-label="Cancel reason" placeholder="Reason for cancelling" value={reason} onChange={(e) => setReason(e.target.value)} />
          <select aria-label="Refund method" value={refundMethod} onChange={(e) => setRefundMethod(e.target.value)}><option>CASH</option><option>CARD</option><option>EFT</option></select>
          {refundMethod !== "CASH" && <input aria-label="Refund reference" placeholder="Refund reference" value={refundRef} onChange={(e) => setRefundRef(e.target.value)} />}
          <button type="button" onClick={() => act(`${base}/cancel`, { reason, refundMethod, refundReference: refundRef || null }, "Layby cancelled")}>Cancel layby</button>
        </div>
      )}
    </div>
  )
}

function StartLayby({ settings, onDone, onError }: { settings: Settings; onDone: (d: Detail) => void; onError: (m: string | null) => void }) {
  const [text, setText] = useState("")
  const [picked, setPicked] = useState<CustomerPick | null>(null)
  const [items, setItems] = useState<CatItem[]>([])
  const [q, setQ] = useState("")
  const [lines, setLines] = useState<{ id: string; name: string; qty: string }[]>([])
  const [deposit, setDeposit] = useState("")
  const [method, setMethod] = useState("CASH")
  const [ref, setRef] = useState("")
  const [months, setMonths] = useState(String(settings.maxMonths))

  useEffect(() => {
    apiClient.get("/api/v1/catalogue/items").then((r) => {
      const p = unwrap<unknown>(r)
      const arr = Array.isArray(p) ? p : Array.isArray((p as { content?: unknown })?.content) ? (p as { content: CatItem[] }).content : []
      setItems(arr as CatItem[])
    }).catch(() => onError("The catalogue could not be loaded."))
  }, [onError])

  const matches = q.trim().length >= 2 ? items.filter((i) => i.name?.toLowerCase().includes(q.trim().toLowerCase())).slice(0, 6) : []
  const submit = async () => {
    onError(null)
    if (!picked) { onError("Choose a customer from the list. A layby needs a customer."); return }
    if (lines.length === 0) { onError("Add at least one item."); return }
    try {
      const r = await apiClient.post("/api/v1/pos/laybys", {
        customerId: picked.id, items: lines.map((l) => ({ catalogueItemId: l.id, qty: Number(l.qty) })),
        deposit: Number(deposit), method, reference: ref || null, months: Number(months) || null,
      })
      onDone(unwrap<Detail>(r))
    } catch (e) { onError(msg(e, "The layby could not be started.")) }
  }
  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 12, marginBottom: 12, fontSize: 12 }}>
      <PosCustomerPicker text={text} picked={picked} onText={setText} onPick={setPicked} />
      <div style={{ marginTop: 8 }}>
        <input aria-label="Find item" placeholder="Find an item" value={q} onChange={(e) => setQ(e.target.value)} />
        {matches.map((m) => (
          <button key={m.id} type="button" onClick={() => { setLines((ls) => ls.some((l) => l.id === m.id) ? ls : [...ls, { id: m.id, name: m.name, qty: "1" }]); setQ("") }}>{m.name}</button>
        ))}
      </div>
      <ul>{lines.map((l) => (
        <li key={l.id}>{l.name}{" "}
          <input aria-label={`Quantity of ${l.name}`} inputMode="decimal" style={{ width: 60 }} value={l.qty}
            onChange={(e) => setLines((ls) => ls.map((x) => x.id === l.id ? { ...x, qty: e.target.value } : x))} />{" "}
          <button type="button" onClick={() => setLines((ls) => ls.filter((x) => x.id !== l.id))}>Remove</button>
        </li>))}
      </ul>
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
        <input aria-label="Deposit" inputMode="decimal" placeholder={`Deposit (at least ${settings.minDepositPct}%)`} value={deposit} onChange={(e) => setDeposit(e.target.value)} />
        <select aria-label="Deposit method" value={method} onChange={(e) => setMethod(e.target.value)}><option>CASH</option><option>CARD</option><option>EFT</option></select>
        {method !== "CASH" && <input aria-label="Deposit reference" placeholder="Approval or reference" value={ref} onChange={(e) => setRef(e.target.value)} />}
        <input aria-label="Months" inputMode="numeric" style={{ width: 60 }} value={months} onChange={(e) => setMonths(e.target.value)} /> months
        <button type="button" onClick={submit}>Start layby</button>
      </div>
    </div>
  )
}

function LaybySettings({ s, onSaved, onError }: { s: Settings; onSaved: (s: Settings) => void; onError: (m: string | null) => void }) {
  const [f, setF] = useState({ enabled: s.enabled, pct: String(s.cancelFeePct), min: String(s.cancelFeeMin), months: String(s.maxMonths), dep: String(s.minDepositPct) })
  const save = async () => {
    onError(null)
    try {
      const r = await apiClient.put("/api/v1/pos/laybys/settings", { enabled: f.enabled, cancelFeePct: Number(f.pct), cancelFeeMin: Number(f.min), maxMonths: Number(f.months), minDepositPct: Number(f.dep) })
      onSaved(unwrap<Settings>(r))
    } catch (e) { onError(msg(e, "Could not save.")) }
  }
  return (
    <div style={{ marginTop: 20, padding: 10, border: "1px solid var(--hf-border)", borderRadius: 6, fontSize: 12 }}>
      <div style={{ fontWeight: 700, marginBottom: 4 }}>Layby settings</div>
      <label><input type="checkbox" checked={f.enabled} onChange={(e) => setF({ ...f, enabled: e.target.checked })} /> Layby is on</label>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginTop: 6 }}>
        <label>Cancellation fee %<br /><input aria-label="Cancellation fee percent" value={f.pct} onChange={(e) => setF({ ...f, pct: e.target.value })} style={{ width: 70 }} /></label>
        <label>At least (R)<br /><input aria-label="Minimum cancellation fee" value={f.min} onChange={(e) => setF({ ...f, min: e.target.value })} style={{ width: 70 }} /></label>
        <label>Longest term (months)<br /><input aria-label="Longest term" value={f.months} onChange={(e) => setF({ ...f, months: e.target.value })} style={{ width: 70 }} /></label>
        <label>Smallest deposit %<br /><input aria-label="Smallest deposit percent" value={f.dep} onChange={(e) => setF({ ...f, dep: e.target.value })} style={{ width: 70 }} /></label>
      </div>
      <div style={{ marginTop: 6 }}><button type="button" onClick={save}>Save layby settings</button></div>
    </div>
  )
}
