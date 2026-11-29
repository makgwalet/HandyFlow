import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Download } from "lucide-react"
import { apiClient } from "../../api/client"
import { downloadCsv } from "./csvExport"
import { todayLocal } from "./pdfDownload"
import { drCr, ledgerCsvRows, ledgerFileBase, postingCount, type GeneralLedger } from "./ledger.logic"

interface AccountOption { id: string; accountCode: string; accountName: string; active: boolean }

const inp: React.CSSProperties = { padding: "8px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, outline: "none" }
const lbl: React.CSSProperties = { display: "block", fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 6, textTransform: "uppercase", letterSpacing: "0.05em" }
const money = (n: number | null) => n == null || n === 0 ? "—" : n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const day = (d: string) => new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })

/** One account's postings with a running balance: the general ledger (audit section 5). */
export default function GeneralLedgerTab() {
  const now = new Date()
  const [code, setCode] = useState("")
  const [from, setFrom] = useState(`${now.getFullYear()}-01-01`)
  const [to, setTo] = useState(todayLocal(now))
  const [ledger, setLedger] = useState<GeneralLedger | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState("")

  const { data: accounts = [] } = useQuery<AccountOption[]>({
    queryKey: ["acc-accounts-balances"],
    queryFn: async () => (await apiClient.get("/api/v1/accounting/accounts/balances")).data?.data ?? [],
  })

  const run = async () => {
    if (!code) { setError("Choose an account"); return }
    setLoading(true); setError("")
    try {
      const res = await apiClient.get("/api/v1/accounting/reports/general-ledger", { params: { accountCode: code, from, to } })
      setLedger((res.data?.data ?? res.data) as GeneralLedger)
    } catch (e: unknown) {
      const message = (e as { response?: { data?: { message?: string } } })?.response?.data?.message
      setLedger(null)
      setError(message || "Could not load the general ledger")
    } finally { setLoading(false) }
  }

  return (
    <div>
      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 20,
        display: "flex", gap: 16, alignItems: "flex-end", flexWrap: "wrap" }}>
        <div>
          <label htmlFor="gl-account" style={lbl}>Account</label>
          <select id="gl-account" value={code} onChange={e => { setCode(e.target.value); setLedger(null) }} style={{ ...inp, minWidth: 260 }}>
            <option value="">Choose an account…</option>
            {accounts.map(a => <option key={a.id} value={a.accountCode}>{a.accountCode} · {a.accountName}{a.active ? "" : " (switched off)"}</option>)}
          </select>
        </div>
        <div><label htmlFor="gl-from" style={lbl}>From</label><input id="gl-from" type="date" value={from} onChange={e => { setFrom(e.target.value); setLedger(null) }} style={inp} /></div>
        <div><label htmlFor="gl-to" style={lbl}>To</label><input id="gl-to" type="date" value={to} onChange={e => { setTo(e.target.value); setLedger(null) }} style={inp} /></div>
        <button onClick={run} disabled={loading}
          style={{ padding: "8px 20px", background: "var(--hf-primary-text)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 700, cursor: "pointer" }}>
          {loading ? "Loading…" : "Run"}
        </button>
      </div>

      {error && <div role="alert" style={{ marginBottom: 12, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}

      {ledger && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          <div style={{ padding: "16px 24px", display: "flex", justifyContent: "space-between", alignItems: "center", borderBottom: "1px solid var(--hf-border-subtle)" }}>
            <div>
              <div style={{ fontSize: 16, fontWeight: 800, color: "var(--hf-text)" }}>{ledger.accountCode} · {ledger.accountName}{ledger.active ? "" : " (switched off)"}</div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{day(ledger.from)} to {day(ledger.to)} · {postingCount(ledger)} posting{postingCount(ledger) === 1 ? "" : "s"}</div>
            </div>
            <button onClick={() => downloadCsv(ledgerFileBase(ledger), ledgerCsvRows(ledger))}
              style={{ display: "inline-flex", alignItems: "center", gap: 5, padding: "6px 12px", borderRadius: 7, border: "1px solid var(--hf-border)", background: "transparent", color: "var(--hf-text-secondary)", fontSize: 12, fontWeight: 700, cursor: "pointer" }}>
              <Download size={12} aria-hidden="true" />CSV
            </button>
          </div>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)" }}>
                {["Date", "Entry", "Description", "Debit", "Credit", "Balance"].map(h => (
                  <th key={h} style={{ textAlign: ["Debit", "Credit", "Balance"].includes(h) ? "right" : "left", padding: "8px 16px", fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              <tr style={{ background: "var(--hf-surface-muted)" }}>
                <td colSpan={5} style={{ padding: "10px 16px", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)" }}>Brought forward</td>
                <td style={{ padding: "10px 16px", textAlign: "right", fontSize: 13, fontWeight: 700 }}>{drCr(ledger.broughtForward)}</td>
              </tr>
              {ledger.lines.map((l, i) => (
                <tr key={(l.journalEntryId ?? "transfer") + i} style={{ borderBottom: "1px solid var(--hf-border-subtle)", fontStyle: l.journalEntryId ? "normal" : "italic" }}>
                  <td style={{ padding: "10px 16px", fontSize: 12, color: "var(--hf-text-muted)" }}>{day(l.entryDate)}</td>
                  <td style={{ padding: "10px 16px", fontFamily: "monospace", fontSize: 12, fontWeight: 700, color: "var(--hf-primary-text)" }}>{l.entryNumber}</td>
                  <td style={{ padding: "10px 16px", fontSize: 12, color: "var(--hf-text-secondary)" }}>{l.lineDescription || l.description}</td>
                  <td style={{ padding: "10px 16px", textAlign: "right", fontSize: 13 }}>{money(l.debit)}</td>
                  <td style={{ padding: "10px 16px", textAlign: "right", fontSize: 13 }}>{money(l.credit)}</td>
                  <td style={{ padding: "10px 16px", textAlign: "right", fontSize: 13, fontWeight: 600 }}>{drCr(l.balance)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr style={{ borderTop: "2px solid var(--hf-border)", background: "var(--hf-surface-muted)" }}>
                <td colSpan={3} style={{ padding: "10px 16px", fontWeight: 700, fontSize: 12 }}>Closing balance</td>
                <td style={{ padding: "10px 16px", textAlign: "right", fontWeight: 700, fontSize: 13 }}>{money(ledger.totalDebit)}</td>
                <td style={{ padding: "10px 16px", textAlign: "right", fontWeight: 700, fontSize: 13 }}>{money(ledger.totalCredit)}</td>
                <td style={{ padding: "10px 16px", textAlign: "right", fontWeight: 800, fontSize: 14 }}>{drCr(ledger.closing)}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      )}
    </div>
  )
}
