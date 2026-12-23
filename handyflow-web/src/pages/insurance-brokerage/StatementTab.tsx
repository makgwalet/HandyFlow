// An adviser's share of a month's recorded income, by policy, using the policy splits. Anyone with access to the module can open their own; people who see
// every client can open anyone's. On screen with a CSV download.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Btn, Empty, ErrorLine, SectionTitle, card, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick, money } from "../insurance/parts"
import { BASE } from "./lookups"
import type { Person } from "./adviser.logic"
import { KINDS, STATEMENT_NOTE, lastCompleteMonth, lineLabel, monthProblem, statementCsv, statementFileName, type Statement } from "./statement.logic"

const todayIso = () => new Date().toISOString().slice(0, 10)

function download(s: Statement) {
  const url = URL.createObjectURL(new Blob(["\uFEFF" + statementCsv(s)], { type: "text/csv;charset=utf-8" }))
  const a = document.createElement("a")
  a.href = url; a.download = statementFileName(s); a.click()
  URL.revokeObjectURL(url)
}

export default function StatementTab() {
  const seesAll = usePermissions(["INSURANCEBROKERAGE_ADMIN", "INSURANCEBROKERAGE_VIEW_ALL"])
  const [month, setMonth] = useState(lastCompleteMonth(todayIso())), [who, setWho] = useState("")
  const problem = monthProblem(month)
  const people = useQuery({ queryKey: ["ib-people"], enabled: seesAll, retry: false, queryFn: async (): Promise<Person[]> => {
    const rows = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(rows) ? rows : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  const { data, isLoading, isError, error } = useQuery({
    queryKey: ["ib-adviser-statement", month, seesAll ? who : ""], enabled: !problem, retry: false,
    queryFn: async () => {
      const params = seesAll && who ? { month, adviserUserId: who } : { month }
      const d = (await apiClient.get(`${BASE}/adviser-statement`, { params })).data as Statement | { data?: Statement }
      return ("lines" in d ? d : d.data) as Statement
    },
  })
  const showClient = !!data?.lines.some(l => l.client !== undefined)
  return (
    <div>
      <SectionTitle right={data && data.lines.length > 0 && <Btn onClick={() => download(data)}>Download CSV</Btn>}>Adviser statement</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{STATEMENT_NOTE}</div>
      <div style={{ ...card, display: "flex", gap: 12, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 8 }}>
        <Input label="Month" type="month" value={month} onChange={setMonth} />
        {seesAll && <Pick label="Adviser" value={who} onChange={setWho} blank="Me" options={(people.data ?? []).map(p => [p.id, p.name] as const)} />}
      </div>
      {problem && <ErrorLine text={problem} />}
      {isError && <ErrorLine text={error instanceof Error ? error.message : "Could not load the statement"} />}
      {isLoading && !problem && <div style={muted}>Loading…</div>}
      {data && (
        <div style={card}>
          <div style={{ fontWeight: 700, marginBottom: 6 }}>{data.adviserName} · {data.month}</div>
          {data.lines.length === 0 ? <Empty>Nothing was recorded for this adviser in this month.</Empty> : (
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Policy</th><th style={th}>Insurer</th>{showClient && <th style={th}>Client</th>}{KINDS.map(([k, l]) => <th key={k} style={{ ...th, textAlign: "right" }}>{l}</th>)}</tr></thead>
              <tbody>
                {data.lines.map((l, i) => (
                  <tr key={l.policyId ?? `none-${i}`}>
                    <td style={td}>{lineLabel(l)}</td><td style={td}>{l.insurer ?? ""}</td>{showClient && <td style={td}>{l.client ?? ""}</td>}
                    {KINDS.map(([k]) => <td key={k} style={{ ...td, textAlign: "right" }}>{money(l.amounts[k] ?? 0)}</td>)}
                  </tr>
                ))}
                <tr><td style={{ ...td, fontWeight: 700 }} colSpan={showClient ? 3 : 2}>Total</td>{KINDS.map(([k]) => <td key={k} style={{ ...td, textAlign: "right", fontWeight: 700 }}>{money(data.totals[k] ?? 0)}</td>)}</tr>
              </tbody>
            </table>
          )}
        </div>
      )}
    </div>
  )
}
