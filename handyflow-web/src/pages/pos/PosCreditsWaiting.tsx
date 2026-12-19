// Refunds given as store credit that have no card yet. Issuing one shows its code once, in the same window the refund screen uses.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { money } from "./posSalesReport.logic"
import { PosStoreCreditIssue } from "./PosStoreCreditIssue"
import type { CreditWaiting } from "./posGiftCard"

export function PosCreditsWaiting() {
  const [rows, setRows] = useState<CreditWaiting[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [open, setOpen] = useState<CreditWaiting | null>(null)

  async function load() {
    setError(null)
    try { const r = await apiClient.get("/api/v1/pos/cards/store-credit/waiting"); setRows((r.data?.data ?? r.data) as CreditWaiting[]) }
    catch (e) { setRows(null); setError((e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not load the credits waiting.") }
  }
  useEffect(() => { void load() }, [])

  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 16 }}>
      <h3 style={{ margin: "0 0 8px", fontSize: 15 }}>Store credit waiting to be issued</h3>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {rows && rows.length === 0 && <p style={{ fontSize: 13 }}>Nothing is waiting. Every store-credit refund has its card.</p>}
      {rows && rows.length > 0 && (
        <table style={{ fontSize: 13, width: "100%" }}>
          <thead><tr><th align="left">Refund</th><th align="left">Customer</th><th align="right">Amount</th><th /></tr></thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.refundId}>
                <td>{r.refundNumber}</td><td>{r.customerName || "—"}</td><td align="right">{money(Number(r.amount))}</td>
                <td align="right"><button type="button" onClick={() => setOpen(r)}>Issue…</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {open && <PosStoreCreditIssue refundId={open.refundId} refundNumber={open.refundNumber} onClose={() => { setOpen(null); void load() }} />}
    </div>
  )
}
