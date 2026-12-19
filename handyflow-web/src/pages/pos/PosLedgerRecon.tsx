// "Ledger check": which POS takings reached the ledger, by shift. Managers only. Read-only: it posts and changes nothing.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { defaultRange, money, rangeProblem } from "./posSalesReport.logic"
import { differenceText, headline, shiftNote, shiftTenderLines, shiftsFor, tendersFor, type Recon } from "./posLedgerRecon.logic"

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "Could not load the report."
}

const th = { padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)", textAlign: "right" as const }
const td = { padding: "6px 8px", fontSize: 13, textAlign: "right" as const, fontVariantNumeric: "tabular-nums" as const }

export default function PosLedgerRecon() {
  const initial = defaultRange()
  const [from, setFrom] = useState(initial.from)
  const [to, setTo] = useState(initial.to)
  const [data, setData] = useState<Recon | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [open, setOpen] = useState<string | null>(null)
  const problem = rangeProblem(from, to)

  async function run() {
    if (problem) { setError(problem); return }
    setBusy(true); setError(null); setOpen(null)
    try {
      const r = await apiClient.get("/api/v1/pos/reports/ledger-reconciliation", { params: { from, to } })
      setData(r.data?.data ?? r.data)
    } catch (e) { setError(message(e)); setData(null) } finally { setBusy(false) }
  }

  return (
    <div style={{ maxWidth: 980 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Ledger check</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        Which takings reached the ledger. POS posts one journal for each closed shift, so sales are grouped by the shift they belong to.
        This report only reads; it posts nothing. Fixing or catching up missing takings is a separate step an accountant approves.
      </p>
      <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap", marginBottom: 12 }}>
        <label style={{ fontSize: 12 }}>From<br /><input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        <label style={{ fontSize: 12 }}>To<br /><input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
        <button type="button" disabled={busy || !!problem} onClick={run}>{busy ? "Loading…" : "Show"}</button>
      </div>
      {problem && <p style={{ color: "#b91c1c", fontSize: 12 }}>{problem}</p>}
      {error && !problem && <p role="alert" style={{ color: "#b91c1c", fontSize: 12 }}>{error}</p>}

      {data && (
        <>
          <p style={{ fontSize: 13, fontWeight: 600 }}>{headline(data)}</p>
          {differenceText(data) && <p role="alert" style={{ fontSize: 12, background: "#fffbeb", border: "1px solid #f59e0b", borderRadius: 8, padding: "6px 10px" }}>{differenceText(data)}</p>}
          {data.buckets.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr>
                <th style={{ ...th, textAlign: "left" }}>Where the takings are</th><th style={th}>Shifts</th>
                <th style={th}>Sales</th><th style={th}>Refunds</th><th style={th}>Net</th><th style={th} />
              </tr></thead>
              <tbody>
                {data.buckets.map((b) => (
                  <>
                    <tr key={b.code} style={{ background: b.notInLedger ? "#fffbeb" : undefined }}>
                      <td style={{ ...td, textAlign: "left" }} title={b.explanation}>{b.label}</td>
                      <td style={td}>{b.shifts}</td><td style={td}>{money(Number(b.salesTotal))}</td>
                      <td style={td}>{money(Number(b.refundsTotal))}</td><td style={td}>{money(Number(b.net))}</td>
                      <td style={td}><button type="button" onClick={() => setOpen(open === b.code ? null : b.code)}>{open === b.code ? "Hide" : "Details"}</button></td>
                    </tr>
                    {open === b.code && (
                      <tr key={b.code + "-d"}><td colSpan={6} style={{ ...td, textAlign: "left", fontSize: 12 }}>
                        <p style={{ margin: "0 0 6px" }}>{b.explanation}</p>
                        {tendersFor(data, b.code).map((t) => (
                          <div key={t.tender}>{t.tender}: {money(Number(t.net))} net</div>
                        ))}
                        {shiftsFor(data, b.code).map((s) => (
                          <div key={s.id} style={{ marginTop: 6 }}>
                            <strong>{s.number}</strong> · {money(Number(s.net))} net · key <code>{s.postingKey}</code>
                            {s.journalError ? <div role="note" style={{ color: "#92400e" }}>{s.journalError}</div> : null}
                            {shiftNote(s) ? <div style={{ color: s.differs ? "#92400e" : undefined }}>{shiftNote(s)}</div> : null}
                            {shiftTenderLines(s).map((l) => <div key={l} style={{ marginLeft: 12, opacity: 0.85 }}>{l}</div>)}
                          </div>
                        ))}
                      </td></tr>
                    )}
                  </>
                ))}
              </tbody>
            </table>
          )}
          {data.shiftsCapped && <p style={{ fontSize: 12 }}>Only the first 500 shifts are listed. Narrow the dates to see the rest.</p>}
          <ul style={{ fontSize: 11, opacity: 0.75, paddingLeft: 18 }}>
            {data.notes.map((n) => <li key={n}>{n}</li>)}
          </ul>
        </>
      )}
    </div>
  )
}
