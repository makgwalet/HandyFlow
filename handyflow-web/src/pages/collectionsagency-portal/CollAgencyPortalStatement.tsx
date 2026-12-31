// The creditor's trust statement for a period, with a running balance. Read-only; can be printed.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { collectionsPortalClient } from "../../api/collectionsPortal.client"
import { adds, defaultPeriod, fmtMoney, lineLabel, periodProblem, previousMonth, type Statement } from "./statement.logic"

const inputStyle: React.CSSProperties = { padding: "7px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, fontFamily: "inherit" }
const cell: React.CSSProperties = { padding: "9px 12px", fontSize: 12.5, borderTop: "1px solid var(--hf-border-subtle)" }
const right: React.CSSProperties = { ...cell, textAlign: "right", whiteSpace: "nowrap" }

export default function CollAgencyPortalStatement({ clientId }: { clientId: string }) {
  const [period, setPeriod] = useState(defaultPeriod())
  const problem = periodProblem(period.from, period.to)
  const q = useQuery<Statement>({
    queryKey: ["ca-portal-statement", clientId, period.from, period.to],
    queryFn: async () => { const r = await collectionsPortalClient.get(`/api/v1/collections-agency/portal/clients/${clientId}/statement`, { params: period }); return r.data?.data ?? r.data },
    enabled: !!clientId && !problem,
  })
  const s = q.data

  return (
    <section style={{ marginBottom: 28 }}>
      <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", flexWrap: "wrap", gap: 8, marginBottom: 10 }}>
        <p style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>Statement</p>
        <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
          <label style={{ fontSize: 12 }} htmlFor="st-from">From</label>
          <input id="st-from" type="date" style={inputStyle} value={period.from} onChange={e => setPeriod(p => ({ ...p, from: e.target.value }))} />
          <label style={{ fontSize: 12 }} htmlFor="st-to">To</label>
          <input id="st-to" type="date" style={inputStyle} value={period.to} onChange={e => setPeriod(p => ({ ...p, to: e.target.value }))} />
          <button onClick={() => setPeriod(previousMonth())} style={{ ...inputStyle, cursor: "pointer", background: "none" }}>Last month</button>
          <button onClick={() => window.print()} disabled={!s} style={{ ...inputStyle, cursor: s ? "pointer" : "not-allowed", background: "none" }}>Print</button>
        </div>
      </div>
      {problem && <p style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>{problem}</p>}
      {q.isLoading && <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>}
      {q.isError && <p style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>The statement could not be loaded. Please try again.</p>}
      {s && !adds(s) && <p style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>This statement does not add up. Please contact the agency before relying on it.</p>}
      {s && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden", background: "var(--hf-surface)" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-sunken)", fontSize: 11.5, textAlign: "left" }}>
                <th style={{ padding: "8px 12px" }}>Date</th><th style={{ padding: "8px 12px" }}>What</th><th style={{ padding: "8px 12px" }}>Reference</th>
                <th style={{ padding: "8px 12px", textAlign: "right" }}>Amount</th><th style={{ padding: "8px 12px", textAlign: "right" }}>Balance held</th>
              </tr>
            </thead>
            <tbody>
              <tr><td style={cell} colSpan={4}>Balance held at the start ({s.from})</td><td style={right}><strong>{fmtMoney(s.openingBalance)}</strong></td></tr>
              {s.lines.length === 0 && <tr><td style={cell} colSpan={5}>No movements in this period.</td></tr>}
              {s.lines.map(l => (
                <tr key={l.id}>
                  <td style={cell}>{l.date}</td>
                  <td style={cell}>{lineLabel(l.type)}{l.accountReference ? ` · account ${l.accountReference}` : ""}</td>
                  <td style={cell}>{l.reference ?? ""}</td>
                  <td style={{ ...right, color: l.signedAmount < 0 ? "var(--hf-warning-text)" : "var(--hf-success-text)" }}>{l.signedAmount < 0 ? "−" : "+"}{fmtMoney(Math.abs(l.signedAmount))}</td>
                  <td style={right}>{fmtMoney(l.balanceAfter)}</td>
                </tr>
              ))}
              <tr><td style={cell} colSpan={4}>Balance held at the end ({s.to})</td><td style={right}><strong>{fmtMoney(s.closingBalance)}</strong></td></tr>
            </tbody>
          </table>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: 0, padding: "10px 12px", borderTop: "1px solid var(--hf-border-subtle)" }}>
            Received {fmtMoney(s.received)} · Reversed {fmtMoney(s.reversed)} · Paid to you {fmtMoney(s.paidToClient)}
          </p>
        </div>
      )}
    </section>
  )
}
