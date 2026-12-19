// Past cash sessions, and one session laid out for checking (phase 2F). Read-only.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { money } from "./posSalesReport.logic"

interface SessionRow { id: string; sessionNumber: string; status: string; tillName?: string | null; openedByName?: string | null; openedAt?: string | null; closedAt?: string | null; cashVariance?: number | null; journalStatus?: string | null }
interface Tender { method: string; salesCount: number; paidIn: number; refundCount: number; paidBack: number; net: number }
export interface Reconciliation {
  sessionId: string; sessionNumber: string; status: string; tillName?: string | null
  openingFloat: number; expectedCash: number; countedCash?: number | null; cashVariance?: number | null
  expectedCashNow: number; changedSinceClose: boolean
  salesTotal: number; refundsTotal: number; netTotal: number
  paymentRecordsKept: boolean; tenders: Tender[]; salesWithoutRecords: number; salesNotMatchingRecords: number
  journalStatus?: string | null; journalError?: string | null; findings: string[]
}

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "That did not work."
}

const when = (s?: string | null) => (s ? new Date(s).toLocaleString("en-ZA") : "")
const ledgerText: Record<string, string> = { POSTED: "Posted", NOT_DUE: "Nothing to post", SKIPPED: "No Accounting", FAILED: "Not posted" }

function Line({ label, value, bold }: { label: string; value: string; bold?: boolean }) {
  return <div style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "3px 0", fontWeight: bold ? 700 : 400 }}><span>{label}</span><span style={{ fontVariantNumeric: "tabular-nums" }}>{value}</span></div>
}

export function ReconciliationDetail({ r }: { r: Reconciliation }) {
  return (
    <div>
      <h4 style={{ margin: "0 0 8px" }}>{r.sessionNumber}{r.tillName ? ` · ${r.tillName}` : ""} ({r.status.toLowerCase()})</h4>

      {r.findings.length === 0
        ? <p style={{ fontSize: 13 }}>Nothing to flag.</p>
        : <ul role="list" aria-label="Findings" style={{ background: "#fffbeb", border: "1px solid #f59e0b", borderRadius: 8, padding: "8px 8px 8px 24px", fontSize: 13 }}>
            {r.findings.map((f, i) => <li key={i}>{f}</li>)}
          </ul>}

      <h5 style={{ margin: "12px 0 4px" }}>Cash</h5>
      <Line label="Opening float" value={money(r.openingFloat)} />
      <Line label="Expected" value={money(r.expectedCash)} />
      {r.changedSinceClose && <Line label="Expected now" value={money(r.expectedCashNow)} />}
      {r.countedCash != null && <Line label="Counted" value={money(r.countedCash)} />}
      {r.cashVariance != null && <Line label="Difference" value={money(r.cashVariance)} bold />}

      <h5 style={{ margin: "12px 0 4px" }}>Sales</h5>
      <Line label="Sales" value={money(r.salesTotal)} />
      <Line label="Refunds" value={money(r.refundsTotal)} />
      <Line label="Net" value={money(r.netTotal)} bold />

      <h5 style={{ margin: "12px 0 4px" }}>By tender</h5>
      {!r.paymentRecordsKept
        ? <p style={{ fontSize: 12, opacity: 0.7 }}>No payment records for this session. Turn on "Keep a payment record" in POS settings to see card and EFT totals here.</p>
        : <table style={{ width: "100%", fontSize: 13, borderCollapse: "collapse" }}>
            <thead><tr><th style={{ textAlign: "left" }}>Tender</th><th style={{ textAlign: "right" }}>Paid in</th><th style={{ textAlign: "right" }}>Paid back</th><th style={{ textAlign: "right" }}>Net</th></tr></thead>
            <tbody>
              {r.tenders.map((t) => (
                <tr key={t.method}>
                  <td>{t.method} ({t.salesCount}{t.refundCount ? ` / ${t.refundCount} back` : ""})</td>
                  <td style={{ textAlign: "right" }}>{money(t.paidIn)}</td>
                  <td style={{ textAlign: "right" }}>{money(t.paidBack)}</td>
                  <td style={{ textAlign: "right" }}>{money(t.net)}</td>
                </tr>
              ))}
            </tbody>
          </table>}

      <h5 style={{ margin: "12px 0 4px" }}>Ledger</h5>
      <Line label="Sales journal" value={r.journalStatus ? (ledgerText[r.journalStatus] ?? r.journalStatus) : "Not known (closed before this was kept)"} />
    </div>
  )
}

export default function PosReconciliation() {
  const [rows, setRows] = useState<SessionRow[] | null>(null)
  const [detail, setDetail] = useState<Reconciliation | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    apiClient.get("/api/v1/pos/cash-sessions", { params: { page: 0, size: 30 } })
      .then((r) => { const d = r.data?.data ?? r.data; setRows(d?.content ?? d ?? []) })
      .catch((e) => { setRows([]); setError(message(e)) })
  }, [])

  async function open(id: string) {
    setBusy(true); setError(null)
    try {
      const r = await apiClient.get(`/api/v1/pos/cash-sessions/${id}/reconciliation`)
      setDetail(r.data?.data ?? r.data)
    } catch (e) { setError(message(e)); setDetail(null) } finally { setBusy(false) }
  }

  return (
    <div style={{ display: "grid", gridTemplateColumns: "minmax(260px, 1fr) minmax(300px, 1.3fr)", gap: 20, maxWidth: 980 }}>
      <div>
        <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Cash-ups</h3>
        <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 8px" }}>The 30 most recent sessions. Pick one to check its cash, tenders and ledger status.</p>
        {rows === null && <p style={{ fontSize: 13 }}>Loading…</p>}
        {rows && rows.length === 0 && <p style={{ fontSize: 13 }}>No cash sessions yet.</p>}
        <ul style={{ listStyle: "none", padding: 0, margin: 0 }}>
          {(rows ?? []).map((s) => (
            <li key={s.id}>
              <button type="button" disabled={busy} onClick={() => open(s.id)}
                style={{ width: "100%", textAlign: "left", padding: "8px 6px", border: "none", borderBottom: "1px solid var(--hf-border)", background: detail?.sessionId === s.id ? "var(--hf-info-soft)" : "transparent", cursor: "pointer" }}>
                <strong>{s.sessionNumber}</strong>{s.tillName ? ` · ${s.tillName}` : ""}
                <span style={{ display: "block", fontSize: 11, opacity: 0.7 }}>
                  {s.status === "OPEN" ? "Open" : when(s.closedAt)}{s.cashVariance ? ` · difference ${money(s.cashVariance)}` : ""}{s.journalStatus === "FAILED" ? " · not posted" : ""}
                </span>
              </button>
            </li>
          ))}
        </ul>
      </div>
      <div>
        {error && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}
        {!detail && !error && <p style={{ fontSize: 13, opacity: 0.7 }}>Pick a session on the left.</p>}
        {detail && <ReconciliationDetail r={detail} />}
      </div>
    </div>
  )
}
