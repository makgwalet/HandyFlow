// "Travel allowance share": a person's own taxable share of their travel allowance. The tax year's share applies until one is set.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { TRAVEL_NOTE, canSetTravelShare, travelShareBody, travelShareProblem, type TravelView } from "./travelElection.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

export default function TravelElectionPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetTravelShare(permissions)
  const q = useQuery<TravelView | undefined>({ queryKey: ["hr-travel-election"], retry: false, queryFn: async () => unwrap<TravelView>(await apiClient.get("/api/v1/hr/travel-election")) })
  const employees = useQuery<any[]>({ queryKey: ["hr-employees"], enabled: mayEdit, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const [empId, setEmpId] = useState("")
  const [pct, setPct] = useState("")
  const [why, setWhy] = useState("")
  const [error, setError] = useState("")
  const [saved, setSaved] = useState("")
  const save = useMutation({
    mutationFn: async () => apiClient.put(`/api/v1/hr/travel-election/employees/${empId}`, travelShareBody(pct, why)),
    onSuccess: () => { setWhy(""); setError(""); setSaved("Saved. It applies to pay runs calculated from now on."); qc.invalidateQueries({ queryKey: ["hr-travel-election"] }) },
    onError: e => { setSaved(""); setError(errText(e, "The share could not be saved.")) },
  })

  const view = q.data
  if (q.isError || !view) return null // no right to see it, or not loaded: show nothing rather than an error
  const people = Array.isArray(view.people) ? view.people : []
  const problem = !empId ? "Choose the employee." : travelShareProblem(pct, why)
  const empList = Array.isArray(employees.data) ? employees.data : (employees.data as any)?.content ?? []

  return (
    <section aria-label="Travel allowance share" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Travel allowance share</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>
        {people.length === 0 ? "Everyone uses the tax year's taxable share of the travel allowance." : `${people.length} ${people.length === 1 ? "person has" : "people have"} their own taxable share.`} {TRAVEL_NOTE}
      </div>
      {mayEdit && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <div>
            <label htmlFor="tre-emp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Employee</label>
            <select id="tre-emp" value={empId} style={field} onChange={e => {
              const id = e.target.value; setEmpId(id); setSaved("")
              const own = people.find(p => p.employeeId === id); setPct(own ? String(own.taxablePercent) : "")
            }}>
              <option value="">Choose…</option>
              {empList.map((e: any) => <option key={e.id} value={e.id}>{e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim()}</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="tre-pct" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Taxable share (%)</label>
            <input id="tre-pct" inputMode="decimal" placeholder="tax year's" value={pct} style={{ ...field, width: 100 }} onChange={e => { setSaved(""); setPct(e.target.value) }} />
          </div>
          <div style={{ flex: "1 1 200px" }}>
            <label htmlFor="tre-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason for the change</label>
            <input id="tre-why" value={why} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setWhy(e.target.value) }} />
          </div>
          <button type="button" aria-label="Save travel allowance share" disabled={!!problem || save.isPending} onClick={() => save.mutate()}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
        </div>
      )}
      {mayEdit && empId && problem && why.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
      {people.length > 0 && (
        <table style={{ width: "100%", fontSize: 13, marginTop: 12, borderCollapse: "collapse" }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th style={{ padding: "4px 0" }}>With their own share</th><th>Travel allowance</th><th>Taxable share</th></tr></thead>
          <tbody>{people.map(p => <tr key={p.employeeId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
            <td style={{ padding: "5px 0" }}>{p.employeeName}</td><td>{p.travelAllowance ?? "—"}</td><td>{p.taxablePercent}%</td></tr>)}</tbody>
        </table>
      )}
      {!mayEdit && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 8 }}>Only a payroll configuration administrator can change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
