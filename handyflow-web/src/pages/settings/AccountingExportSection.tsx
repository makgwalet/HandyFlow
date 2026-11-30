// src/pages/settings/AccountingExportSection.tsx
//
// Issued invoices as a file Xero or Sage can import, and a pointer to API keys and webhooks for anything live.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { downloadCsv } from "../invoicing/csv"
import { FORMATS, exportFileName, exportParams, lastMonth, rangeError, type ExportFormat } from "../invoicing/accountingExport.logic"

const input: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }
const label: React.CSSProperties = { display: "flex", flexDirection: "column", gap: 4, fontSize: 13, color: "var(--hf-text-muted)" }
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

export default function AccountingExportSection() {
  const [first, last] = lastMonth(new Date())
  const [format, setFormat] = useState<ExportFormat>("xero")
  const [from, setFrom] = useState(first)
  const [to, setTo] = useState(last)
  const [salesAccount, setSalesAccount] = useState("")
  const [taxStandard, setTaxStandard] = useState("")
  const [taxZero, setTaxZero] = useState("")
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState<{ text: string; bad: boolean } | null>(null)

  async function run() {
    const bad = rangeError(from, to)
    if (bad) { setMsg({ text: bad, bad: true }); return }
    const req = { format, from, to, salesAccount, taxStandard, taxZero }
    setBusy(true); setMsg(null)
    try {
      const res = await apiClient.get("/api/v1/invoicing/export/accounting", { params: exportParams(req), responseType: "text", transformResponse: [(d: unknown) => d] })
      const csv = typeof res?.data === "string" ? res.data : ""
      const lines = csv.split("\r\n").filter(Boolean).length - 1
      if (lines <= 0) { setMsg({ text: "No issued invoices in those dates.", bad: false }); return }
      downloadCsv(exportFileName(req), csv)
      setMsg({ text: `Saved ${lines} invoice line${lines === 1 ? "" : "s"}.`, bad: false })
    } catch (e) {
      setMsg({ text: apiMsg(e, "The file could not be made. Please try again."), bad: true })
    } finally { setBusy(false) }
  }

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
      <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-muted)" }}>
        One row per invoice line, in rand before VAT. Drafts, cancelled and voided invoices are left out. Check the column names against your package's current import template before the first import.
      </p>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
        <label style={label}>Format
          <select style={input} aria-label="Format" value={format} onChange={e => setFormat(e.target.value as ExportFormat)}>
            {FORMATS.map(f => <option key={f.value} value={f.value}>{f.label}</option>)}
          </select>
        </label>
        <label style={label}>From<input style={input} type="date" aria-label="From" value={from} onChange={e => setFrom(e.target.value)} /></label>
        <label style={label}>To<input style={input} type="date" aria-label="To" value={to} onChange={e => setTo(e.target.value)} /></label>
      </div>
      {format !== "generic" && (
        <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
          <label style={label}>Sales account code<input style={input} aria-label="Sales account code" value={salesAccount} placeholder="200" onChange={e => setSalesAccount(e.target.value)} /></label>
          <label style={label}>VAT name for 15%<input style={input} aria-label="VAT name for 15%" value={taxStandard} placeholder="15% (VAT on Income)" onChange={e => setTaxStandard(e.target.value)} /></label>
          <label style={label}>VAT name for zero-rated<input style={input} aria-label="VAT name for zero-rated" value={taxZero} placeholder="Zero Rated" onChange={e => setTaxZero(e.target.value)} /></label>
        </div>
      )}
      <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
        <button style={btn} onClick={run} disabled={busy}>{busy ? "Preparing..." : "Download CSV"}</button>
        {msg && <span role={msg.bad ? "alert" : "status"} style={{ fontSize: 12, color: msg.bad ? "var(--hf-danger-text)" : "var(--hf-text-faint)" }}>{msg.text}</span>}
      </div>
      <p style={{ margin: 0, fontSize: 12, color: "var(--hf-text-faint)" }}>
        For a live connection use an API key limited to invoicing (read only) or a webhook for INVOICE_ISSUED, INVOICE_PAYMENT_RECORDED, INVOICE_VOIDED, CREDIT_NOTE_ISSUED or RECEIPT_RECORDED. Both are set up under the security module's public API settings.
      </p>
    </div>
  )
}
