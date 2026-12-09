// Financial year end: set the month, see the checklist and figures, and draft the closing journal (never posted from here).
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { errorOf, money, unwrap } from "./bookkeeping.logic"
import { closingBody, draftedMessage, MONTHS, monthBody, monthName, resultWord, yearEndMonthProblem, type YearEnd } from "./yearend.logic"
import ClientScope from "./ClientScope"
import { btn, card, danger, field, muted, primary, right, td, th } from "./ui"

export default function YearEndTab() { return <ClientScope>{id => <Year clientId={id} />}</ClientScope> }

function Year({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canManage = usePermissions(["BOOKKEEPING_MANAGE", "BOOKKEEPING_ADMIN"])
  const base = `/api/v1/bookkeeping/clients/${clientId}/year-end`
  const [year, setYear] = useState<number | null>(null), [month, setMonth] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null), [done, setDone] = useState<string | null>(null)
  const key = ["bk-year-end", clientId, year]
  const q = useQuery({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(base, { params: year == null ? {} : { endYear: year } })) as YearEnd })
  const refresh = () => qc.invalidateQueries({ queryKey: ["bk-year-end", clientId] })

  const saveMonth = useMutation({
    mutationFn: async () => unwrap(await apiClient.put(base, monthBody(month as number))),
    onSuccess: () => { setError(null); setDone(null); refresh() }, onError: e => setError(errorOf(e)),
  })
  const draft = useMutation({
    mutationFn: async () => unwrap(await apiClient.post(`${base}/closing-journal`, closingBody(v?.endYear ?? null))) as { entryNumber?: string },
    onSuccess: j => { setDone(draftedMessage(j?.entryNumber)); setError(null); refresh(); qc.invalidateQueries({ queryKey: ["bk-journals"] }) },
    onError: e => setError(errorOf(e)),
  })
  const v = q.data
  const monthShown = month ?? v?.yearEndMonth ?? null
  const monthProblem = yearEndMonthProblem(monthShown)
  const changed = monthShown != null && monthShown !== v?.yearEndMonth

  return (
    <div>
      <p style={muted}>Check a client's year is ready, then draft the <b>closing journal</b> that moves the year's revenue and expenses to retained earnings. It is saved as a draft and still has to be posted under Journals. This does not work out tax, depreciation or accruals, produce statements or lock the year.</p>
      {done && <div role="status" style={card}>{done}</div>}
      <div style={card}>
        <label style={muted}>Financial year ends in{" "}
          <select aria-label="Year end month" value={monthShown ?? ""} disabled={!canManage} onChange={e => { setMonth(e.target.value ? Number(e.target.value) : null); setDone(null) }} style={field}>
            <option value="">Choose month</option>
            {MONTHS.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}
          </select>
        </label>{" "}
        {canManage && <button style={btn} disabled={!changed || monthProblem != null || saveMonth.isPending} onClick={() => saveMonth.mutate()}>Save year end</button>}
        {v?.endYear != null && (
          <label style={{ ...muted, marginLeft: 12 }}>Year ending {monthName(v.yearEndMonth)}{" "}
            <input aria-label="Year ending" type="number" value={v.endYear} onChange={e => setYear(e.target.value ? Number(e.target.value) : null)} style={{ ...field, width: 80 }} />
          </label>
        )}
        {error && <p role="alert" style={danger}>{error}</p>}
      </div>
      {q.isLoading && <p style={muted}>Loading…</p>}
      {v && v.yearEndMonth != null && (
        <div style={card}>
          <p style={muted}>{v.from} to {v.to} · posted journals only</p>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
            <thead><tr><th style={th}>Figure</th><th style={{ ...th, ...right }}>Amount</th></tr></thead>
            <tbody>
              <tr style={{ borderTop: "1px solid var(--hf-border)" }}><td style={td}>Revenue</td><td style={{ ...td, ...right }}>{money(v.revenue)}</td></tr>
              <tr style={{ borderTop: "1px solid var(--hf-border)" }}><td style={td}>Expenses</td><td style={{ ...td, ...right }}>{money(v.expenses)}</td></tr>
              <tr style={{ borderTop: "2px solid var(--hf-border)" }}><td style={td}><b>{resultWord(v.netProfit)}</b></td><td style={{ ...td, ...right, fontWeight: 700 }}>{money(Math.abs(v.netProfit))}</td></tr>
            </tbody>
          </table>
          {v.warnings.length > 0 && <ul role="alert" style={danger}>{v.warnings.map((w, i) => <li key={i}>{w}</li>)}</ul>}
          {v.closingNumber && <p style={muted}>Closing journal {v.closingNumber} already exists for this year.</p>}
          {!v.canDraft && v.problem && !v.closingNumber && <p style={muted}>{v.problem}</p>}
          {canManage && <button style={primary} disabled={!v.canDraft || draft.isPending} onClick={() => draft.mutate()}>Draft closing journal</button>}
        </div>
      )}
      {v && v.yearEndMonth == null && v.problem && <p style={muted}>{v.problem}</p>}
    </div>
  )
}
