// Who shares a policy's commission. Everyone who can open the policy sees it; only admins can change it. It changes the by-adviser income report only.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, inp, muted } from "../projects/tabs/pmKit"
import { Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import type { Person } from "./adviser.logic"
import { MAX_ADVISERS, SPLIT_NOTE, emptyLine, evenShares, linesFromRows, splitProblem, splitRequest, splitSummary, splitTotal, type SplitLine, type SplitRow } from "./splits.logic"

const P = `${BASE}/policies`

export default function SplitPanel({ policyId }: { policyId: string }) {
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const [editing, setEditing] = useState(false)
  const rows = useQuery({ queryKey: ["ib-split", policyId], retry: false, queryFn: async (): Promise<SplitRow[]> => {
    const d = (await apiClient.get(`${P}/${policyId}/splits`)).data as SplitRow[] | { data?: SplitRow[] }
    return Array.isArray(d) ? d : (d.data ?? [])
  } })
  const people = useQuery({ queryKey: ["ib-people"], enabled: isAdmin && editing, retry: false, queryFn: async (): Promise<Person[]> => {
    const r = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(r) ? r : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  return (
    <div style={{ margin: "14px 0 4px" }}>
      <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>Adviser split</div>
        {isAdmin && <Btn small onClick={() => setEditing(true)}>Change</Btn>}
      </div>
      {rows.isError ? <ErrorLine text="Could not load the split." />
        : <div style={{ fontSize: 13, padding: "5px 0" }}>{rows.isLoading ? "Loading…" : splitSummary(rows.data ?? [])}</div>}
      {editing && <SplitDialog policyId={policyId} current={rows.data ?? []} people={people.data ?? []} loadFailed={people.isError} onClose={() => setEditing(false)} />}
    </div>
  )
}

function SplitDialog({ policyId, current, people, loadFailed, onClose }: { policyId: string; current: SplitRow[]; people: Person[]; loadFailed: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const [lines, setLines] = useState<SplitLine[]>(() => (current.length ? linesFromRows(current) : []))
  const [err, setErr] = useState("")
  const problem = splitProblem(lines)
  const save = useMutation({
    mutationFn: () => apiClient.put(`${P}/${policyId}/splits`, splitRequest(lines)),
    onSuccess: () => { toast.success(lines.length ? "Split saved" : "Split removed"); qc.invalidateQueries({ queryKey: ["ib-split", policyId] }); qc.invalidateQueries({ queryKey: ["ib-income"] }); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save the split")),
  })
  const set = (i: number, patch: Partial<SplitLine>) => setLines(ls => ls.map((l, j) => (j === i ? { ...l, ...patch } : l)))
  const addLine = () => setLines(ls => { const next = [...ls, emptyLine()]; return next.map((l, i) => ({ ...l, percent: evenShares(next.length)[i] })) })
  const options = people.map(p => [p.id, p.name] as const)
  return (
    <Dialog title="Adviser split" onClose={onClose} width={560}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : lines.length ? "Save split" : "Remove split"}</Btn></>}>
      <div style={{ ...muted, marginBottom: 10 }}>{SPLIT_NOTE}</div>
      {loadFailed && <ErrorLine text="Could not load the list of people." />}
      {lines.length === 0 && <div style={{ fontSize: 13, marginBottom: 8 }}>This policy is not split. Add advisers to share its commission.</div>}
      {lines.map((l, i) => (
        <div key={i} style={{ display: "grid", gridTemplateColumns: "1fr 90px auto", gap: 8, alignItems: "end", marginBottom: 6 }}>
          <Pick label={i === 0 ? "Adviser" : ""} value={l.adviserUserId} onChange={v => set(i, { adviserUserId: v })} blank="Choose…" options={options} />
          <label style={{ fontSize: 12 }}>{i === 0 ? "Percent" : ""}
            <input type="number" min={1} max={100} step={1} value={l.percent ?? ""} aria-label={`Percent for line ${i + 1}`} style={inp}
              onChange={e => set(i, { percent: e.target.value === "" ? null : Number(e.target.value) })} />
          </label>
          <Btn small onClick={() => setLines(ls => ls.filter((_, j) => j !== i))}>Remove</Btn>
        </div>
      ))}
      <div style={{ display: "flex", gap: 8, alignItems: "center", marginTop: 8 }}>
        {lines.length < MAX_ADVISERS && <Btn small onClick={addLine}>Add adviser</Btn>}
        {lines.length >= 2 && <Btn small onClick={() => setLines(ls => ls.map((l, i) => ({ ...l, percent: evenShares(ls.length)[i] })))}>Share evenly</Btn>}
        {lines.length > 0 && <span style={{ ...muted, marginLeft: "auto" }}>Total {splitTotal(lines)}%</span>}
      </div>
      {problem && lines.length > 0 && <div style={{ color: "var(--hf-danger, #b91c1c)", fontSize: 12, marginTop: 8 }}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
