// A client's trial balance, profit and loss and balance sheet, read from posted journals only.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorOf, money, unwrap } from "./bookkeeping.logic"
import { defaultRange, draftsNote, rangeProblem, resultWord, type Report, type RSection } from "./reports.logic"
import ClientScope from "./ClientScope"
import { btn, card, danger, field, muted, right, td, th } from "./ui"

export default function ReportsTab() { return <ClientScope>{id => <Reports clientId={id} />}</ClientScope> }

const row = { borderTop: "1px solid var(--hf-border)" } as const
const total = { borderTop: "2px solid var(--hf-border)", fontWeight: 700 } as const

function Lines({ s }: { s: RSection }) {
  return <>{s.lines.map(l => <tr key={l.code} style={row}><td style={td}>{l.code} {l.name}</td><td style={{ ...td, ...right }}>{money(l.amount)}</td></tr>)}</>
}

function Reports({ clientId }: { clientId: string }) {
  const [range, setRange] = useState(() => defaultRange(new Date()))
  const problem = rangeProblem(range[0], range[1])
  const q = useQuery({
    queryKey: ["bk-report", clientId, range[0], range[1]], enabled: !problem, retry: false,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/bookkeeping/clients/${clientId}/reports`, { params: { from: range[0], to: range[1] } })) as Report,
  })
  const [pdfError, setPdfError] = useState<string | null>(null)
  const pdf = async () => {
    setPdfError(null)
    try {
      const res = await apiClient.get(`/api/v1/bookkeeping/clients/${clientId}/reports/pdf`, { params: { from: range[0], to: range[1] }, responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" })); window.open(url, "_blank"); setTimeout(() => URL.revokeObjectURL(url), 60000)
    } catch (e) { setPdfError(errorOf(e)) }
  }
  const r = q.data?.report
  const note = q.data ? draftsNote(q.data.draftJournalsInRange) : null
  return (
    <div>
      <p style={muted}>Read from <b>posted journals only</b>. These are working figures for the practice: they include no tax, accruals or depreciation unless those have been journalled, and make no claim to follow any reporting standard. Opening balances must be posted (see Opening balances) to appear.</p>
      <div style={card}>
        <label style={muted}>From <input aria-label="Report from" type="date" value={range[0]} onChange={e => setRange([e.target.value, range[1]])} style={field} /></label>{" "}
        <label style={muted}>To <input aria-label="Report to" type="date" value={range[1]} onChange={e => setRange([range[0], e.target.value])} style={field} /></label>
        {" "}<button type="button" style={btn} disabled={!!problem || !r} onClick={pdf}>Download PDF</button>
        {pdfError && <p role="alert" style={danger}>{pdfError}</p>}
        {problem && <p style={muted}>{problem}</p>}
        {q.isError && <p role="alert" style={danger}>{errorOf(q.error)}</p>}
        {note && <p role="status" style={muted}>{note}</p>}
      </div>
      {r && (
        <>
          <div style={card}>
            <h3 style={{ margin: "0 0 6px" }}>Profit and loss <span style={muted}>{range[0]} to {range[1]}</span></h3>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}><tbody>
              <tr><td style={{ ...td, fontWeight: 700 }}>Revenue</td><td /></tr>
              <Lines s={r.pnl.revenue} />
              <tr style={row}><td style={td}><b>Total revenue</b></td><td style={{ ...td, ...right, fontWeight: 700 }}>{money(r.pnl.revenue.total)}</td></tr>
              <tr><td style={{ ...td, fontWeight: 700 }}>Expenses</td><td /></tr>
              <Lines s={r.pnl.expenses} />
              <tr style={row}><td style={td}><b>Total expenses</b></td><td style={{ ...td, ...right, fontWeight: 700 }}>{money(r.pnl.expenses.total)}</td></tr>
              <tr style={total}><td style={td}>{resultWord(r.pnl.netProfit)}</td><td style={{ ...td, ...right }}>{money(Math.abs(r.pnl.netProfit))}</td></tr>
            </tbody></table>
          </div>
          <div style={card}>
            <h3 style={{ margin: "0 0 6px" }}>Balance sheet <span style={muted}>as at {range[1]}</span></h3>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}><tbody>
              <tr><td style={{ ...td, fontWeight: 700 }}>Assets</td><td /></tr>
              <Lines s={r.sheet.assets} />
              <tr style={total}><td style={td}>Total assets</td><td style={{ ...td, ...right }}>{money(r.sheet.assets.total)}</td></tr>
              <tr><td style={{ ...td, fontWeight: 700 }}>Liabilities</td><td /></tr>
              <Lines s={r.sheet.liabilities} />
              <tr style={row}><td style={td}><b>Total liabilities</b></td><td style={{ ...td, ...right, fontWeight: 700 }}>{money(r.sheet.liabilities.total)}</td></tr>
              <tr><td style={{ ...td, fontWeight: 700 }}>Equity</td><td /></tr>
              <Lines s={r.sheet.equity} />
              <tr style={row}><td style={td}>Profit not yet closed to retained earnings</td><td style={{ ...td, ...right }}>{money(r.sheet.unclosedProfit)}</td></tr>
              <tr style={total}><td style={td}>Total equity and liabilities</td><td style={{ ...td, ...right }}>{money(r.sheet.totalEquityAndLiabilities)}</td></tr>
            </tbody></table>
            {!r.sheet.balanced && <p role="alert" style={danger}>The balance sheet does not balance. Check for an account with an unrecognised type, or an opening balance that has not been posted.</p>}
          </div>
          <div style={card}>
            <h3 style={{ margin: "0 0 6px" }}>Trial balance <span style={muted}>as at {range[1]}</span></h3>
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Account</th><th style={{ ...th, ...right }}>Debit</th><th style={{ ...th, ...right }}>Credit</th></tr></thead>
              <tbody>
                {r.trial.rows.map(l => <tr key={l.code} style={row}><td style={td}>{l.code} {l.name}</td><td style={{ ...td, ...right }}>{l.debit ? money(l.debit) : "—"}</td><td style={{ ...td, ...right }}>{l.credit ? money(l.credit) : "—"}</td></tr>)}
                <tr style={total}><td style={td}>Total</td><td style={{ ...td, ...right }}>{money(r.trial.totalDebit)}</td><td style={{ ...td, ...right }}>{money(r.trial.totalCredit)}</td></tr>
              </tbody>
            </table>
            {!r.trial.balanced && <p role="alert" style={danger}>The trial balance does not balance.</p>}
            {r.trial.rows.length === 0 && <p style={muted}>Nothing has been posted up to this date.</p>}
          </div>
        </>
      )}
    </div>
  )
}
