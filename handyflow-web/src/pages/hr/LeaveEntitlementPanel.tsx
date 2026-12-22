// "Leave days a year": the company's leave entitlement and the people who have their own. Standard until set.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import {
  SCHEDULE_HINT, STANDARD_NOTE, canSetEntitlement, companyBody, figuresOf, figuresProblem, personBody, summaryLine, unchangedFigures,
  type EntitlementView, type Figures,
} from "./leaveEntitlement.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

function FigureInputs({ id, f, onChange }: { id: string; f: Figures; onChange: (f: Figures) => void }) {
  const box = (key: keyof Figures, label: string) => (
    <div>
      <label htmlFor={`${id}-${key}`} style={{ display: "block", fontSize: 12, marginBottom: 3 }}>{label}</label>
      <input id={`${id}-${key}`} inputMode="decimal" placeholder="standard" value={f[key]} style={{ ...field, width: 92 }} onChange={e => onChange({ ...f, [key]: e.target.value })} />
    </div>
  )
  return <>{box("annualDays", "Annual days a year")}{box("sickDays", "Sick days in 36 months")}{box("familyDays", "Family days a year")}</>
}

export default function LeaveEntitlementPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetEntitlement(permissions)
  const q = useQuery<EntitlementView | undefined>({ queryKey: ["hr-leave-entitlements"], retry: false, queryFn: async () => unwrap<EntitlementView>(await apiClient.get("/api/v1/hr/leave-entitlements")) })
  const employees = useQuery<any[]>({ queryKey: ["hr-employees"], enabled: mayEdit, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const view = q.data
  const company = view?.company
  const [fig, setFig] = useState<Figures | null>(null)
  const [bySchedule, setBySchedule] = useState<boolean | null>(null)
  const [why, setWhy] = useState("")
  const [error, setError] = useState("")
  const [saved, setSaved] = useState("")
  const [empId, setEmpId] = useState("")
  const [pfig, setPfig] = useState<Figures>({ annualDays: "", sickDays: "", familyDays: "" })
  const [pwhy, setPwhy] = useState("")

  const done = (msg: string) => { setError(""); setSaved(msg); qc.invalidateQueries({ queryKey: ["hr-leave-entitlements"] }); qc.invalidateQueries({ queryKey: ["leave-balances"] }) }
  const saveCompany = useMutation({
    mutationFn: async (v: { f: Figures; sw: boolean }) => apiClient.put("/api/v1/hr/leave-entitlements/company", companyBody(v.f, v.sw, why)),
    onSuccess: () => { setWhy(""); setFig(null); setBySchedule(null); done("Saved. It applies to leave earned and requested from now on.") },
    onError: e => { setSaved(""); setError(errText(e, "The company figures could not be saved.")) },
  })
  const savePerson = useMutation({
    mutationFn: async () => apiClient.put(`/api/v1/hr/leave-entitlements/employees/${empId}`, personBody(pfig, pwhy)),
    onSuccess: () => { setPwhy(""); done("Saved for that person.") },
    onError: e => { setSaved(""); setError(errText(e, "The figures could not be saved.")) },
  })

  if (q.isError || !view || !company) return null // no right to see it, or not loaded: show nothing rather than an error on the leave screen
  const cur = figuresOf(company)
  const f = fig ?? cur
  const sw = bySchedule ?? company.countBySchedule
  const cProblem = figuresProblem(f, why)
  const cSame = unchangedFigures(f, cur) && sw === company.countBySchedule
  const pProblem = !empId ? "Choose the employee." : figuresProblem(pfig, pwhy)
  const people = Array.isArray(view.people) ? view.people : []
  const empList = Array.isArray(employees.data) ? employees.data : (employees.data as any)?.content ?? []

  return (
    <section aria-label="Leave days a year" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Leave days a year</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>{summaryLine(company)} {STANDARD_NOTE}</div>
      {mayEdit && (
        <>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <FigureInputs id="lec" f={f} onChange={x => { setSaved(""); setFig(x) }} />
            <div style={{ flex: "1 1 200px" }}>
              <label htmlFor="lec-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason for the change</label>
              <input id="lec-why" value={why} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setWhy(e.target.value) }} />
            </div>
          </div>
          <label style={{ display: "flex", gap: 10, alignItems: "flex-start", marginTop: 10, cursor: "pointer" }}>
            <input type="checkbox" aria-label="Count leave days from each person's work schedule" checked={sw} onChange={e => { setSaved(""); setBySchedule(e.target.checked) }} style={{ marginTop: 3 }} />
            <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}><strong style={{ color: "var(--hf-text)" }}>Count leave days from each person's work schedule.</strong> {SCHEDULE_HINT}</span>
          </label>
          <button type="button" aria-label="Save company leave days" disabled={!!cProblem || cSame || saveCompany.isPending} onClick={() => saveCompany.mutate({ f, sw })}
            style={{ marginTop: 10, padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: cProblem || cSame ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
          {!cSame && cProblem && why.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{cProblem}</div>}

          <div style={{ fontWeight: 700, fontSize: 13, margin: "16px 0 6px" }}>One person's own figures</div>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <div>
              <label htmlFor="lep-emp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Employee</label>
              <select id="lep-emp" value={empId} style={field} onChange={e => {
                const id = e.target.value; setEmpId(id); setSaved("")
                const own = people.find(p => p.employeeId === id); setPfig(figuresOf(own))
              }}>
                <option value="">Choose…</option>
                {empList.map((e: any) => <option key={e.id} value={e.id}>{e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim()}</option>)}
              </select>
            </div>
            <FigureInputs id="lep" f={pfig} onChange={x => { setSaved(""); setPfig(x) }} />
            <div style={{ flex: "1 1 200px" }}>
              <label htmlFor="lep-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason for the change</label>
              <input id="lep-why" value={pwhy} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setPwhy(e.target.value) }} />
            </div>
            <button type="button" aria-label="Save this person's leave days" disabled={!!pProblem || savePerson.isPending} onClick={() => savePerson.mutate()}
              style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: pProblem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
          </div>
        </>
      )}
      {people.length > 0 && (
        <table style={{ width: "100%", fontSize: 13, marginTop: 12, borderCollapse: "collapse" }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th style={{ padding: "4px 0" }}>With their own figures</th><th>Annual</th><th>Sick</th><th>Family</th></tr></thead>
          <tbody>{people.map(p => <tr key={p.employeeId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
            <td style={{ padding: "5px 0" }}>{p.employeeName}</td><td>{p.inForceAnnual}</td><td>{p.inForceSick}</td><td>{p.inForceFamily}</td></tr>)}</tbody>
        </table>
      )}
      {!mayEdit && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 8 }}>Only an HR manager can change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
