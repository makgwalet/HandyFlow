// src/pages/settings/OpeningDebtorsSection.tsx
//
// Brings unpaid invoices over from the previous system. They are issued with their original numbers and dates, and are not posted to the ledger.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { readPreview, toRows, type OpeningPreview, type OpeningRow } from "../invoicing/openingDebtors.logic"

const URL = "/api/v1/invoicing/opening-debtors"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }
const money = (n: number | null) => n == null ? "" : "R " + n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export default function OpeningDebtorsSection() {
  const [rows, setRows] = useState<OpeningRow[]>([])
  const [preview, setPreview] = useState<OpeningPreview | null>(null)
  const [err, setErr] = useState("")
  const [done, setDone] = useState("")
  const [busy, setBusy] = useState(false)

  const pick = async (f: File | undefined) => {
    setErr(""); setDone(""); setPreview(null); setRows([])
    if (!f) return
    const { rows: r, error } = toRows(await f.text())
    if (error) { setErr(error); return }
    setRows(r); setBusy(true)
    try {
      const res = await apiClient.post(URL + "/preview", { rows: r })
      const p = readPreview(res.data?.data ?? res.data)
      if (!p) setErr("The server sent back something unexpected"); else setPreview(p)
    } catch (e) { setErr(apiMsg(e, "Could not check the file")) } finally { setBusy(false) }
  }

  const run = async () => {
    setErr(""); setBusy(true)
    try {
      const res = await apiClient.post(URL, { rows })
      const d = res.data?.data ?? res.data
      setDone(`Imported ${d?.invoices ?? rows.length} invoices.`); setPreview(null); setRows([])
    } catch (e) { setErr(apiMsg(e, "Could not import")) } finally { setBusy(false) }
  }

  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
        Upload a CSV with one row per unpaid invoice. Columns: customer, invoice number, invoice date, due date (optional), amount outstanding (VAT included).
        Customers must already exist, spelt the same. The invoices are issued with their original numbers and dates, with no VAT, and are not posted to the ledger: put the opening balance in your opening journal.
      </div>
      <input type="file" accept=".csv,text/csv" aria-label="Opening debtors file" onChange={e => pick(e.target.files?.[0])} style={{ marginBottom: 12, fontSize: 13 }} />
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginBottom: 10 }}>{err}</div>}
      {done && <div role="status" style={{ fontSize: 13, color: "var(--hf-accent-text)", marginBottom: 10 }}>{done}</div>}
      {preview && (
        <div>
          <div style={{ fontSize: 13, marginBottom: 8 }}>
            {preview.lines.length} invoices, {money(preview.total)} in total.{" "}
            {preview.problems > 0 ? <strong style={{ color: "var(--hf-danger-text)" }}>{preview.problems} with a problem. Fix the file and upload it again.</strong> : "All rows are fine."}
          </div>
          <div style={{ maxHeight: 280, overflow: "auto", border: "1px solid var(--hf-border)", borderRadius: 8, marginBottom: 12 }}>
            <table style={{ width: "100%", fontSize: 12, borderCollapse: "collapse" }}>
              <thead><tr><th align="left">Line</th><th align="left">Customer</th><th align="left">Invoice</th><th align="left">Date</th><th align="left">Due</th><th align="right">Amount</th><th align="left">Problem</th></tr></thead>
              <tbody>
                {preview.lines.map(l => (
                  <tr key={l.line} style={l.problem ? { background: "var(--hf-danger-bg)" } : undefined}>
                    <td>{l.line}</td><td>{l.customer}</td><td>{l.invoiceNumber}</td><td>{l.invoiceDate ?? ""}</td><td>{l.dueDate ?? ""}</td>
                    <td align="right">{money(l.amount)}</td><td>{l.problem ?? ""}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <button onClick={run} disabled={busy || !preview.canImport} style={{ ...btn, opacity: preview.canImport ? 1 : 0.5 }}>{busy ? "Working..." : `Import ${preview.lines.length} invoices`}</button>
        </div>
      )}
    </div>
  )
}
