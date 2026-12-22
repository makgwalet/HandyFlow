// "Agreed deductions": loans, union dues, attachment orders and staff purchases taken from net pay. Nothing is taken until one is entered.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { DEDUCTION_NOTE, KINDS, canEnterDeductions, deductionBody, deductionProblem, emptyForm, needsTotal, reasonProblem, statusText, type Deduction, type DeductionForm } from "./deductions.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback
const money = (n: number | null | undefined) => (n == null ? "—" : n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))
const small = { padding: "4px 10px", border: "1px solid var(--hf-border)", borderRadius: 6, background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" } as const

export default function DeductionsPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEnter = canEnterDeductions(permissions)
  const q = useQuery<Deduction[] | undefined>({ queryKey: ["hr-deductions"], retry: false, queryFn: async () => unwrap<Deduction[]>(await apiClient.get("/api/v1/hr/deductions")) })
  const employees = useQuery<any[]>({ queryKey: ["hr-employees"], enabled: mayEnter, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const [f, setF] = useState<DeductionForm>(emptyForm())
  const [file, setFile] = useState<File | null>(null)
  const [acting, setActing] = useState<{ id: string; what: "pause" | "resume" | "cancel"; reason: string } | null>(null)
  const [error, setError] = useState("")
  const [saved, setSaved] = useState("")

  const refresh = () => qc.invalidateQueries({ queryKey: ["hr-deductions"] })
  const add = useMutation({
    mutationFn: async () => {
      const res = await apiClient.post(`/api/v1/hr/employees/${f.employeeId}/deductions`, deductionBody(f))
      const made = unwrap<Deduction>(res)
      if (file && made?.id) { const fd = new FormData(); fd.append("file", file); await apiClient.post(`/api/v1/hr/deductions/${made.id}/files`, fd) }
      return made
    },
    onSuccess: () => { setF(emptyForm()); setFile(null); setError(""); setSaved("Deduction entered. It starts with the first pay run on or after its start date."); refresh() },
    onError: e => { setSaved(""); setError(errText(e, "The deduction could not be entered.")) },
  })
  const act = useMutation({
    mutationFn: async (v: { id: string; what: string; reason: string }) => apiClient.post(`/api/v1/hr/deductions/${v.id}/${v.what}`, { reason: v.reason.trim() }),
    onSuccess: () => { setActing(null); setError(""); setSaved("Saved."); refresh() },
    onError: e => { setSaved(""); setError(errText(e, "That could not be saved.")) },
  })

  const rows = q.data
  if (q.isError || !Array.isArray(rows)) return null // no right to see it, or not loaded: show nothing rather than an error
  const problem = deductionProblem(f)
  const empList = Array.isArray(employees.data) ? employees.data : (employees.data as any)?.content ?? []
  const live = rows.filter(d => d.status !== "CANCELLED")

  return (
    <section aria-label="Agreed deductions" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Agreed deductions</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>
        {live.length === 0 ? "None entered: nothing is taken from net pay." : `${live.length} in force or paused.`} {DEDUCTION_NOTE}
      </div>
      {mayEnter && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <div>
            <label htmlFor="ded-emp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Employee</label>
            <select id="ded-emp" value={f.employeeId} style={field} onChange={e => { setSaved(""); setF({ ...f, employeeId: e.target.value }) }}>
              <option value="">Choose…</option>
              {empList.map((e: any) => <option key={e.id} value={e.id}>{e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim()}</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="ded-kind" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Kind</label>
            <select id="ded-kind" value={f.kind} style={field} onChange={e => { setSaved(""); setF({ ...f, kind: e.target.value }) }}>{KINDS.map(k => <option key={k.value} value={k.value}>{k.label}</option>)}</select>
          </div>
          <div style={{ flex: "1 1 180px" }}>
            <label htmlFor="ded-desc" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Description</label>
            <input id="ded-desc" value={f.description} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setF({ ...f, description: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="ded-inst" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Taken each pay</label>
            <input id="ded-inst" inputMode="decimal" value={f.instalment} style={{ ...field, width: 100 }} onChange={e => { setSaved(""); setF({ ...f, instalment: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="ded-total" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Total owed{needsTotal(f.kind) ? "" : " (optional)"}</label>
            <input id="ded-total" inputMode="decimal" value={f.total} style={{ ...field, width: 110 }} onChange={e => { setSaved(""); setF({ ...f, total: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="ded-start" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Starts</label>
            <input id="ded-start" type="date" value={f.startDate} style={field} onChange={e => { setSaved(""); setF({ ...f, startDate: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="ded-prio" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Priority</label>
            <input id="ded-prio" inputMode="numeric" placeholder="100" value={f.priority} style={{ ...field, width: 70 }} onChange={e => { setSaved(""); setF({ ...f, priority: e.target.value }) }} />
          </div>
          <div style={{ flex: "1 1 240px" }}>
            <label htmlFor="ded-consent" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Consent or order it rests on</label>
            <input id="ded-consent" value={f.consentRef} placeholder="e.g. Signed loan agreement, 1 March 2027" style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setF({ ...f, consentRef: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="ded-file" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Attach the document (optional)</label>
            <input id="ded-file" type="file" style={{ fontSize: 12 }} onChange={e => setFile(e.target.files?.[0] ?? null)} />
          </div>
          <button type="button" aria-label="Enter deduction" disabled={!!problem || add.isPending} onClick={() => add.mutate()}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Enter</button>
        </div>
      )}
      {mayEnter && problem && f.consentRef.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
      {rows.length > 0 && (
        <table style={{ width: "100%", fontSize: 13, marginTop: 12, borderCollapse: "collapse" }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th style={{ padding: "4px 0" }}>Employee</th><th>Deduction</th><th>Each pay</th><th>Owing</th><th>Priority</th><th>Status</th><th>Rests on</th><th /></tr></thead>
          <tbody>{rows.map(d => (
            <tr key={d.id} style={{ borderTop: "1px solid var(--hf-border-subtle)", opacity: d.status === "CANCELLED" ? 0.6 : 1 }}>
              <td style={{ padding: "5px 0" }}>{d.employeeName}</td>
              <td>{d.kindLabel}: {d.description}</td><td>{money(d.instalment)}</td><td>{d.balance == null ? "ongoing" : money(d.balance)}</td><td>{d.priority}</td>
              <td>{statusText(d)}</td><td>{d.consentRef}</td>
              <td>{mayEnter && d.status !== "CANCELLED" && (
                <span style={{ display: "inline-flex", gap: 6 }}>
                  <button type="button" style={small} aria-label={`${d.status === "PAUSED" ? "Resume" : "Pause"} ${d.description}`} onClick={() => setActing({ id: d.id, what: d.status === "PAUSED" ? "resume" : "pause", reason: "" })}>{d.status === "PAUSED" ? "Resume" : "Pause"}</button>
                  <button type="button" style={small} aria-label={`Cancel ${d.description}`} onClick={() => setActing({ id: d.id, what: "cancel", reason: "" })}>Cancel</button>
                </span>)}</td>
            </tr>))}</tbody>
        </table>
      )}
      {acting && (
        <div style={{ display: "flex", gap: 10, alignItems: "flex-end", marginTop: 10, flexWrap: "wrap" }}>
          <div style={{ flex: "1 1 240px" }}>
            <label htmlFor="ded-reason" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason to {acting.what}</label>
            <input id="ded-reason" value={acting.reason} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => setActing({ ...acting, reason: e.target.value })} />
          </div>
          <button type="button" aria-label="Confirm" disabled={!!reasonProblem(acting.reason) || act.isPending} onClick={() => act.mutate(acting)} style={{ ...small, padding: "8px 14px" }}>Confirm</button>
          <button type="button" style={{ ...small, padding: "8px 14px" }} onClick={() => setActing(null)}>Leave as it is</button>
        </div>
      )}
      {!mayEnter && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 8 }}>Only someone who prepares payroll can enter or change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
