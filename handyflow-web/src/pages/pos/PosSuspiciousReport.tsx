// POS-9: who stands out (refunds, voids, discounts, paid-outs, short shifts per cashier) and a CSV of every transaction. Managers and administrators.

import { useState } from "react"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { defaultRange, money, rangeProblem } from "./posSalesReport.logic"

interface Person {
  key: string; name: string; sales: number; salesTotal: number; discountTotal: number
  refunds: number; refundsTotal: number; voids: number; voidsTotal: number
  paidOuts: number; paidOutsTotal: number; shortShifts: number; shortTotal: number; flags: string[]
}
interface Fraud { from: string; to: string; everyone: Person; people: Person[]; notes: string[] }

const msg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
const th = { textAlign: "left" as const, padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)" }
const td = { padding: "6px 8px", fontSize: 13 }
const num = { ...td, textAlign: "right" as const, fontVariantNumeric: "tabular-nums" as const }

export default function PosSuspiciousReport() {
  const allowed = usePermissions(["POS_MANAGE", "POS_ADMIN"])
  const initial = defaultRange()
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [data, setData] = useState<Fraud | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  if (!allowed) return null
  const problem = rangeProblem(from, to)

  const run = async () => {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/reports/suspicious-activity", { params: { from, to } })
      setData(r.data?.data ?? r.data)
    } catch (e) { setError(msg(e, "Could not load the report.")); setData(null) } finally { setBusy(false) }
  }

  const exportCsv = async () => {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/exports/transactions.csv", { params: { from, to }, responseType: "blob" })
      const url = URL.createObjectURL(new Blob([r.data], { type: "text/csv;charset=utf-8" }))
      const a = document.createElement("a")
      a.href = url; a.download = `pos-transactions-${from}-to-${to}.csv`
      document.body.appendChild(a); a.click(); a.remove()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
    } catch (e) { setError(msg(e, "The export failed.")) } finally { setBusy(false) }
  }

  return (
    <div style={{ maxWidth: 900, marginTop: 28 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Who stands out, and export</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Refunds, voids, discounts, cash paid-outs and short shifts per cashier. A flag is a reason to look, not proof.
      </p>
      <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12 }}>From<br /><input aria-label="Activity from" type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label style={{ fontSize: 12 }}>To<br /><input aria-label="Activity to" type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
        <button type="button" disabled={busy} onClick={run}>Show</button>
        <button type="button" disabled={busy} onClick={exportCsv}>Download all transactions (CSV)</button>
      </div>
      {error && <div role="alert" style={{ color: "#b00020", marginBottom: 8 }}>{error}</div>}
      {data && (
        <>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr>
              <th style={th}>Cashier</th><th style={th}>Sales</th><th style={th}>Refunds</th><th style={th}>Voids</th>
              <th style={th}>Discounts</th><th style={th}>Paid-outs</th><th style={th}>Short shifts</th>
            </tr></thead>
            <tbody>
              {data.people.map((p) => (
                <tr key={p.key} style={p.flags.length ? { background: "rgba(176,0,32,0.06)" } : undefined}>
                  <td style={td}>
                    {p.name}
                    {p.flags.map((f) => <div key={f} style={{ fontSize: 11, color: "#b00020" }}>⚑ {f}</div>)}
                  </td>
                  <td style={num}>{p.sales} · {money(p.salesTotal)}</td>
                  <td style={num}>{p.refunds} · {money(p.refundsTotal)}</td>
                  <td style={num}>{p.voids} · {money(p.voidsTotal)}</td>
                  <td style={num}>{money(p.discountTotal)}</td>
                  <td style={num}>{p.paidOuts} · {money(p.paidOutsTotal)}</td>
                  <td style={num}>{p.shortShifts}</td>
                </tr>
              ))}
              {data.people.length === 0 && <tr><td style={td} colSpan={7}>No activity in these days.</td></tr>}
            </tbody>
          </table>
          <ul style={{ fontSize: 11, opacity: 0.7, marginTop: 8 }}>{data.notes.map((n) => <li key={n}>{n}</li>)}</ul>
        </>
      )}
    </div>
  )
}
