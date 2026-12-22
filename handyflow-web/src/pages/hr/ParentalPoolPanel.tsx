// "Shared parental leave": a pool of days for one family, split between two parents by HR and put on each balance when HR presses the button.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { POOLS_URL, canManagePools, canPutOnBalance, createProblem, plain, poolLine, shareProblem, type Pool, type PoolView } from "./parentalPool.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn = { padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 13 }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

function PoolCard({ pool, mayApply, employees, onDone, onError }: { pool: Pool; mayApply: boolean; employees: { id: string; name: string }[]; onDone: (m: string) => void; onError: (m: string) => void }) {
  const [emp, setEmp] = useState(""), [days, setDays] = useState(""), [why, setWhy] = useState("")
  const problem = shareProblem(pool, emp, days, why)
  const share = useMutation({
    mutationFn: async () => apiClient.put(`${POOLS_URL}/${pool.id}/shares`, { employeeId: emp, days: Number(days), reason: why }),
    onSuccess: () => { setDays(""); setWhy(""); onDone("Share saved.") }, onError: e => onError(errText(e, "The share could not be saved.")),
  })
  const put = useMutation({
    mutationFn: async (employeeId: string) => apiClient.post(`${POOLS_URL}/${pool.id}/shares/${employeeId}/put-on-balance`, { reason: "Put on balance from the pool" }),
    onSuccess: () => onDone("Days put on the balance."), onError: e => onError(errText(e, "The days could not be put on the balance.")),
  })
  const close = useMutation({
    mutationFn: async () => apiClient.post(`${POOLS_URL}/${pool.id}/close`, { reason: "Pool closed by HR" }),
    onSuccess: () => onDone("Pool closed."), onError: e => onError(errText(e, "The pool could not be closed.")),
  })
  return (
    <div role="group" aria-label={`Pool ${pool.label}`} style={{ border: "1px solid var(--hf-border-subtle)", borderRadius: 8, padding: 12, marginTop: 8 }}>
      <div style={{ fontWeight: 600, fontSize: 13 }}>{pool.label}{pool.status === "CLOSED" ? " (closed)" : ""}</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{poolLine(pool)}</div>
      {pool.members.map(m => (
        <div key={m.employeeId} style={{ display: "flex", gap: 10, alignItems: "center", fontSize: 13, marginTop: 6, flexWrap: "wrap" }}>
          <span>{m.employeeName}: {plain(m.allocatedDays)} days, {plain(m.appliedDays)} on the balance</span>
          {mayApply && pool.status === "ACTIVE" && m.toPutOnBalance > 0 &&
            <button type="button" style={btn} onClick={() => put.mutate(m.employeeId)}>Put {plain(m.toPutOnBalance)} days on balance</button>}
        </div>))}
      {pool.status === "ACTIVE" && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", marginTop: 10 }}>
        <div><label htmlFor={`pp-emp-${pool.id}`} style={{ display: "block", fontSize: 12 }}>Parent</label>
          <select id={`pp-emp-${pool.id}`} value={emp} style={field} onChange={e => setEmp(e.target.value)}><option value="">Choose…</option>{employees.map(e => <option key={e.id} value={e.id}>{e.name}</option>)}</select></div>
        <div><label htmlFor={`pp-days-${pool.id}`} style={{ display: "block", fontSize: 12 }}>Share in days</label><input id={`pp-days-${pool.id}`} inputMode="decimal" value={days} style={{ ...field, width: 90 }} onChange={e => setDays(e.target.value)} /></div>
        <div><label htmlFor={`pp-why-${pool.id}`} style={{ display: "block", fontSize: 12 }}>Reason</label><input id={`pp-why-${pool.id}`} value={why} style={{ ...field, width: 200 }} onChange={e => setWhy(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!!problem || share.isPending} onClick={() => share.mutate()}>Save share</button>
        <button type="button" style={btn} onClick={() => close.mutate()}>Close pool</button>
      </div>}
      {pool.status === "ACTIVE" && emp && days !== "" && problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
    </div>)
}

export default function ParentalPoolPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayManage = canManagePools(permissions)
  const q = useQuery<PoolView | undefined>({ queryKey: ["hr-parental-pools"], retry: false, queryFn: async () => unwrap<PoolView>(await apiClient.get(POOLS_URL)) })
  const employees = useQuery<any>({ queryKey: ["hr-employees"], enabled: mayManage, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const [label, setLabel] = useState(""), [total, setTotal] = useState(""), [why, setWhy] = useState("")
  const [error, setError] = useState(""), [saved, setSaved] = useState("")
  const done = (m: string) => { setError(""); setSaved(m); qc.invalidateQueries({ queryKey: ["hr-parental-pools"] }); qc.invalidateQueries({ queryKey: ["leave-balances"] }) }
  const create = useMutation({
    mutationFn: async () => apiClient.post(POOLS_URL, { label, totalDays: Number(total), reason: why }),
    onSuccess: () => { setLabel(""); setTotal(""); setWhy(""); done("Pool started.") }, onError: e => { setSaved(""); setError(errText(e, "The pool could not be started.")) },
  })
  if (q.isError || !q.data || !Array.isArray(q.data.pools)) return null // no right to see it, or not loaded: show nothing on the leave screen
  const list = Array.isArray(employees.data) ? employees.data : employees.data?.content ?? []
  const people = list.map((e: any) => ({ id: e.id, name: e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim() }))
  const problem = createProblem(label, total, why)
  return (
    <section aria-label="Shared parental leave" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Shared parental leave</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 8px" }}>{q.data.note}</div>
      {q.data.pools.length === 0 && <div style={{ fontSize: 13 }}>No pools yet.</div>}
      {q.data.pools.map(p => <PoolCard key={p.id} pool={p} mayApply={canPutOnBalance(permissions)} employees={people} onDone={done} onError={m => { setSaved(""); setError(m) }} />)}
      {mayManage && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end", marginTop: 12 }}>
        <div><label htmlFor="pp-label" style={{ display: "block", fontSize: 12 }}>Label (no child's name or ID)</label><input id="pp-label" value={label} style={{ ...field, width: 200 }} onChange={e => setLabel(e.target.value)} /></div>
        <div><label htmlFor="pp-total" style={{ display: "block", fontSize: 12 }}>Days for the family</label><input id="pp-total" inputMode="decimal" value={total} style={{ ...field, width: 90 }} onChange={e => setTotal(e.target.value)} /></div>
        <div><label htmlFor="pp-why" style={{ display: "block", fontSize: 12 }}>Reason</label><input id="pp-why" value={why} style={{ ...field, width: 200 }} onChange={e => setWhy(e.target.value)} /></div>
        <button type="button" style={btn} disabled={!!problem || create.isPending} onClick={() => create.mutate()}>Start pool</button>
      </div>}
      {mayManage && label !== "" && problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 6 }}>{error}</div>}
      {saved && <div role="status" style={{ fontSize: 12, color: "var(--hf-success-text-strong)", marginTop: 6 }}>{saved}</div>}
    </section>)
}
