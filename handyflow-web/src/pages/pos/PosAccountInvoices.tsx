// Sales on account with no finished invoice, with a retry for each. Managers only. Nothing is issued: a retry makes a DRAFT in Invoicing.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { money } from "./posSalesReport.logic"
import { canRetry, rowNote, stateText, type AccountInvoiceRow } from "./posAccountInvoices.logic"

function message(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
}

const th = { padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", textAlign: "left" as const }
const td = { padding: "6px 8px", fontSize: 13, verticalAlign: "top" as const }

export default function PosAccountInvoices() {
  const [rows, setRows] = useState<AccountInvoiceRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)

  async function load(keepMessage = false) {
    if (!keepMessage) setError(null)
    try {
      const r = await apiClient.get("/api/v1/pos/account-invoices")
      setRows(r.data?.data ?? r.data ?? [])
    } catch (e) { setError(message(e, "Could not load the list.")); setRows(null) }
  }
  useEffect(() => { void load() }, [])

  async function retry(row: AccountInvoiceRow) {
    setBusyId(row.saleId); setError(null); setDone(null)
    try {
      const r = await apiClient.post(`/api/v1/pos/transactions/${row.saleId}/invoice`)
      const made = (r.data?.data ?? r.data) as AccountInvoiceRow | undefined
      setDone(`Draft invoice ${made?.invoiceNumber ?? ""} made for ${row.transactionNumber}. Review and issue it in Invoicing.`.replace("  ", " "))
    } catch (e) { setError(message(e, "The invoice could not be made.")) } finally { setBusyId(null); await load(true) }
  }

  return (
    <div style={{ maxWidth: 960 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Account sales without an invoice</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        A sale on account is revenue that is in no shift journal. It needs an invoice in Invoicing. Making one here only creates a draft: nothing is issued or sent.
        Only the last 200 are shown. POS keeps the link to the invoice, never what is owed.
      </p>
      {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
      {done && <p role="status" style={{ fontSize: 12 }}>{done}</p>}
      {rows === null && !error && <p style={{ fontSize: 13 }}>Loading…</p>}
      {rows && rows.length === 0 && <p style={{ fontSize: 13, fontWeight: 600 }}>Every sale on account has an invoice.</p>}
      {rows && rows.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Sale</th><th style={th}>Customer</th><th style={{ ...th, textAlign: "right" }}>Total</th><th style={th}>Invoice</th><th style={th}></th></tr></thead>
          <tbody>
            {rows.map((r) => {
              const note = rowNote(r)
              return (
                <tr key={r.saleId}>
                  <td style={td}>{r.transactionNumber}<br /><span style={{ fontSize: 11, opacity: 0.7 }}>{r.soldAt ? new Date(r.soldAt).toLocaleDateString("en-ZA") : ""}</span></td>
                  <td style={td}>{r.customerName ?? "No customer"}</td>
                  <td style={{ ...td, textAlign: "right", fontVariantNumeric: "tabular-nums" }}>{money(Number(r.total))}</td>
                  <td style={td}>{stateText(r.state)}{note && <div style={{ fontSize: 11, opacity: 0.8 }}>{note}</div>}</td>
                  <td style={td}>
                    {canRetry(r) && (
                      <button type="button" disabled={busyId !== null} onClick={() => retry(r)}>
                        {busyId === r.saleId ? "Making…" : r.state === "FAILED" ? "Retry" : "Make draft invoice"}
                      </button>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}
    </div>
  )
}
