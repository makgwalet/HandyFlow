// "Cost centres and pay groups": where each person's pay is costed, and which people a pay run covers. Nothing applies until they are set up.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { COSTING_NOTE, assignBody, assignProblem, canSetUpCosting, costCentreProblem, payGroupProblem, type CostingView } from "./costing.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback
const small = { padding: "4px 10px", border: "1px solid var(--hf-border)", borderRadius: 6, background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" } as const
const primary = (off: boolean) => ({ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: off ? "var(--hf-text-faint)" : "var(--hf-primary)" }) as const

export default function CostingPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetUpCosting(permissions)
  const q = useQuery<CostingView | undefined>({ queryKey: ["hr-costing"], retry: false, queryFn: async () => unwrap<CostingView>(await apiClient.get("/api/v1/hr/costing")) })
  const employees = useQuery<any[]>({ queryKey: ["hr-employees"], enabled: mayEdit, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const [code, setCode] = useState(""), [ccName, setCcName] = useState(""), [groupName, setGroupName] = useState("")
  const [empId, setEmpId] = useState(""), [cc, setCc] = useState(""), [grp, setGrp] = useState(""), [why, setWhy] = useState("")
  const [error, setError] = useState(""), [saved, setSaved] = useState("")
  const done = (msg: string) => { setError(""); setSaved(msg); qc.invalidateQueries({ queryKey: ["hr-costing"] }) }
  const fail = (e: any) => { setSaved(""); setError(errText(e, "That could not be saved.")) }
  const addCc = useMutation({ mutationFn: async () => apiClient.post("/api/v1/hr/costing/cost-centres", { code: code.trim(), name: ccName.trim() }), onSuccess: () => { setCode(""); setCcName(""); done("Cost centre added.") }, onError: fail })
  const addGroup = useMutation({ mutationFn: async () => apiClient.post("/api/v1/hr/costing/pay-groups", { name: groupName.trim() }), onSuccess: () => { setGroupName(""); done("Pay group added.") }, onError: fail })
  const toggle = useMutation({ mutationFn: async (v: { kind: "cost-centres" | "pay-groups"; id: string; active: boolean }) => apiClient.put(`/api/v1/hr/costing/${v.kind}/${v.id}/active`, { active: v.active }), onSuccess: () => done("Saved."), onError: fail })
  const assign = useMutation({ mutationFn: async () => apiClient.put(`/api/v1/hr/costing/employees/${empId}`, assignBody(cc, grp, why)), onSuccess: () => { setWhy(""); done("Saved. It applies to pay runs calculated from now on.") }, onError: fail })

  const v = q.data
  if (q.isError || !v) return null // no right to see it, or not loaded: show nothing rather than an error
  const centres = Array.isArray(v.costCentres) ? v.costCentres : [], groups = Array.isArray(v.payGroups) ? v.payGroups : [], people = Array.isArray(v.people) ? v.people : []
  const empList = Array.isArray(employees.data) ? employees.data : (employees.data as any)?.content ?? []
  const ccProblem = costCentreProblem(code, ccName), gProblem = payGroupProblem(groupName), aProblem = assignProblem(empId, why)

  return (
    <section aria-label="Cost centres and pay groups" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Cost centres and pay groups</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>
        {centres.length === 0 && groups.length === 0 ? "None set up: everyone is paid and costed as before." : `${centres.length} cost ${centres.length === 1 ? "centre" : "centres"}, ${groups.length} pay ${groups.length === 1 ? "group" : "groups"}.`} {COSTING_NOTE}
      </div>

      {mayEdit && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 10 }}>
          <div><label htmlFor="cc-code" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Cost centre code</label><input id="cc-code" value={code} style={{ ...field, width: 110 }} onChange={e => { setSaved(""); setCode(e.target.value) }} /></div>
          <div><label htmlFor="cc-name" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Cost centre name</label><input id="cc-name" value={ccName} style={field} onChange={e => { setSaved(""); setCcName(e.target.value) }} /></div>
          <button type="button" aria-label="Add cost centre" disabled={!!ccProblem || addCc.isPending} onClick={() => addCc.mutate()} style={primary(!!ccProblem)}>Add</button>
          <div style={{ width: 24 }} />
          <div><label htmlFor="pg-name" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Pay group name</label><input id="pg-name" value={groupName} style={field} onChange={e => { setSaved(""); setGroupName(e.target.value) }} /></div>
          <button type="button" aria-label="Add pay group" disabled={!!gProblem || addGroup.isPending} onClick={() => addGroup.mutate()} style={primary(!!gProblem)}>Add</button>
        </div>
      )}

      {(centres.length > 0 || groups.length > 0) && (
        <div style={{ display: "flex", gap: 24, flexWrap: "wrap", fontSize: 13, marginBottom: 10 }}>
          <ul style={{ margin: 0, padding: 0, listStyle: "none" }}>{centres.map(c => (
            <li key={c.id} style={{ opacity: c.active ? 1 : 0.6, padding: "2px 0" }}>{c.code} · {c.name}{c.active ? "" : " (off)"}{" "}
              {mayEdit && <button type="button" style={small} aria-label={`${c.active ? "Switch off" : "Switch on"} ${c.code}`} onClick={() => toggle.mutate({ kind: "cost-centres", id: c.id, active: !c.active })}>{c.active ? "Switch off" : "Switch on"}</button>}</li>))}</ul>
          <ul style={{ margin: 0, padding: 0, listStyle: "none" }}>{groups.map(g => (
            <li key={g.id} style={{ opacity: g.active ? 1 : 0.6, padding: "2px 0" }}>{g.name}{g.active ? "" : " (off)"}{" "}
              {mayEdit && <button type="button" style={small} aria-label={`${g.active ? "Switch off" : "Switch on"} ${g.name}`} onClick={() => toggle.mutate({ kind: "pay-groups", id: g.id, active: !g.active })}>{g.active ? "Switch off" : "Switch on"}</button>}</li>))}</ul>
        </div>
      )}

      {mayEdit && (centres.length > 0 || groups.length > 0) && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <div><label htmlFor="as-emp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Employee</label>
            <select id="as-emp" value={empId} style={field} onChange={e => { setSaved(""); setEmpId(e.target.value) }}><option value="">Choose…</option>
              {empList.map((e: any) => <option key={e.id} value={e.id}>{e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim()}</option>)}</select></div>
          <div><label htmlFor="as-cc" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Cost centre</label>
            <select id="as-cc" value={cc} style={field} onChange={e => setCc(e.target.value)}><option value="">None</option>{centres.filter(c => c.active).map(c => <option key={c.id} value={c.id}>{c.code} · {c.name}</option>)}</select></div>
          <div><label htmlFor="as-grp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Pay group</label>
            <select id="as-grp" value={grp} style={field} onChange={e => setGrp(e.target.value)}><option value="">None</option>{groups.filter(g => g.active).map(g => <option key={g.id} value={g.id}>{g.name}</option>)}</select></div>
          <div style={{ flex: "1 1 200px" }}><label htmlFor="as-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason</label>
            <input id="as-why" value={why} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setWhy(e.target.value) }} /></div>
          <button type="button" aria-label="Save assignment" disabled={!!aProblem || assign.isPending} onClick={() => assign.mutate()} style={primary(!!aProblem)}>Save</button>
        </div>
      )}

      {people.length > 0 && (
        <table style={{ width: "100%", fontSize: 13, marginTop: 12, borderCollapse: "collapse" }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th style={{ padding: "4px 0" }}>Employee</th><th>Cost centre</th><th>Pay group</th></tr></thead>
          <tbody>{people.map(p => <tr key={p.employeeId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}><td style={{ padding: "5px 0" }}>{p.employeeName}</td><td>{p.costCentre ?? "None"}</td><td>{p.payGroup ?? "None"}</td></tr>)}</tbody>
        </table>
      )}
      {!mayEdit && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 8 }}>Only someone who configures payroll can change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
