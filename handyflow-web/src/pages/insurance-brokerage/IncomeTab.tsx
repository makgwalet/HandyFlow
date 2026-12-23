// Income as recorded over a date range, by insurer, client or adviser. Sums of recorded amounts only: no costs are recorded here, so there is no
// profit or margin figure, and nothing is posted. Only admins and people who can see every client are allowed to open it.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Empty, ErrorLine, SectionTitle, card, muted, th, td } from "../projects/tabs/pmKit"
import { Input, money } from "../insurance/parts"
import { BASE } from "./lookups"
import { type Person } from "./adviser.logic"
import { COLUMNS, GROUPS, NOT_A_PROFIT_NOTE, amountOf, defaultRange, emptyLine, rangeProblem, receivedLine, rowLabel, type IncomeRow } from "./income.logic"

interface Report { from: string; to: string; totals: Record<string, number>; byClient: IncomeRow[]; byInsurer: IncomeRow[]; byAdviser: IncomeRow[]; byBranch?: IncomeRow[] }
const todayIso = () => new Date().toISOString().slice(0, 10)

export default function IncomeTab() {
  const start = defaultRange(todayIso())
  const [from, setFrom] = useState(start.from), [to, setTo] = useState(start.to), [group, setGroup] = useState<(typeof GROUPS)[number][0]>("byInsurer")
  const problem = rangeProblem(from, to)
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ["ib-income", from, to], enabled: !problem, retry: false,
    queryFn: async () => (await apiClient.get(`${BASE}/income-report`, { params: { from, to } })).data as Report,
  })
  const people = useQuery({ queryKey: ["ib-people"], retry: false, queryFn: async (): Promise<Person[]> => {
    const rows = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(rows) ? rows : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  const rows = data ? data[group] ?? [] : []
  return (
    <div>
      <SectionTitle>Income</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{NOT_A_PROFIT_NOTE} Clawbacks are shown beside commission and are not taken off it.</div>
      <div style={{ ...card, display: "flex", gap: 12, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 8 }}>
        <Input label="From" type="date" value={from} onChange={setFrom} />
        <Input label="To" type="date" value={to} onChange={setTo} />
        <label>Group
          <select value={group} onChange={e => setGroup(e.target.value as typeof group)} style={{ display: "block" }}>
            {GROUPS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </select>
        </label>
      </div>
      {problem && <ErrorLine text={problem} />}
      {isError ? <ErrorLine text={String((error as { message?: string })?.message ?? "Could not load the report")} /> : isLoading ? <Empty>Loading…</Empty> : data && (
        <div>
          <div style={{ ...muted, marginBottom: 6 }}>{receivedLine(data.totals)}</div>
          <div style={{ ...card, padding: 0, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>{GROUPS.find(g => g[0] === group)?.[1].replace("By ", "")}</th>{COLUMNS.map(([k, l]) => <th key={k} style={{ ...th, textAlign: "right" }}>{l}</th>)}</tr></thead>
              <tbody>
                {rows.map(r => <tr key={r.id ?? "none"}><td style={td}>{rowLabel(group, r, people.data ?? [])}</td>{COLUMNS.map(([k]) => <td key={k} style={{ ...td, textAlign: "right" }}>{money(amountOf(r.totals, k))}</td>)}</tr>)}
                {rows.length > 0 && <tr><td style={{ ...td, fontWeight: 600 }}>All</td>{COLUMNS.map(([k]) => <td key={k} style={{ ...td, textAlign: "right", fontWeight: 600 }}>{money(amountOf(data.totals, k))}</td>)}</tr>}
              </tbody>
            </table>
            {emptyLine(rows) && <Empty>{emptyLine(rows)}</Empty>}
          </div>
          <div style={{ ...muted, marginTop: 6 }}>
            Insurer commission is what was matched to policies on statements dated in the range, less charge-back lines. Statement lines not yet matched to a policy are shown under "No client".
            Commission paid by clients is by the day the payment was recorded. Fees charged and waived are by the day charged; fees paid are by the day paid.
            Expected commission is for terms starting in the range, beside what has been matched to those same records.
          </div>
        </div>)}
    </div>
  )
}
