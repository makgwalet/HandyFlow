// "Recurring allowances": regular taxable allowances paid with every pay. Nothing is paid until one is entered.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ALLOWANCE_NOTE, allowanceBody, allowanceProblem, allowanceStatus, canEnterAllowances, emptyAllowance, reasonProblem, type Allowance, type AllowanceForm } from "./recurringEarnings.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback
const money = (n: number) => n.toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const small = { padding: "4px 10px", border: "1px solid var(--hf-border)", borderRadius: 6, background: "var(--hf-surface)", fontSize: 12, cursor: "pointer", color: "var(--hf-text-secondary)" } as const

export default function RecurringEarningsPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEnter = canEnterAllowances(permissions)
  const q = useQuery<Allowance[] | undefined>({ queryKey: ["hr-recurring-earnings"], retry: false, queryFn: async () => unwrap<Allowance[]>(await apiClient.get("/api/v1/hr/recurring-earnings")) })
  const employees = useQuery<any[]>({ queryKey: ["hr-employees"], enabled: mayEnter, queryFn: async () => unwrap<any>(await apiClient.get("/api/v1/hr/employees?size=200&status=ACTIVE")) ?? [] })
  const [f, setF] = useState<AllowanceForm>(emptyAllowance())
  const [acting, setActing] = useState<{ id: string; what: "pause" | "resume" | "cancel"; reason: string } | null>(null)
  const [error, setError] = useState("")
  const [saved, setSaved] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: ["hr-recurring-earnings"] })
  const add = useMutation({
    mutationFn: async () => apiClient.post(`/api/v1/hr/employees/${f.employeeId}/recurring-earnings`, allowanceBody(f)),
    onSuccess: () => { setF(emptyAllowance()); setError(""); setSaved("Allowance entered. It is paid from the first pay run that covers its start date."); refresh() },
    onError: e => { setSaved(""); setError(errText(e, "The allowance could not be entered.")) },
  })
  const act = useMutation({
    mutationFn: async (v: { id: string; what: string; reason: string }) => apiClient.post(`/api/v1/hr/recurring-earnings/${v.id}/${v.what}`, { reason: v.reason.trim() }),
    onSuccess: () => { setActing(null); setError(""); setSaved("Saved."); refresh() },
    onError: e => { setSaved(""); setError(errText(e, "That could not be saved.")) },
  })

  const rows = q.data
  if (q.isError || !Array.isArray(rows)) return null // no right to see it, or not loaded: show nothing rather than an error
  const problem = allowanceProblem(f)
  const empList = Array.isArray(employees.data) ? employees.data : (employees.data as any)?.content ?? []
  const live = rows.filter(a => a.status !== "CANCELLED")

  return (
    <section aria-label="Recurring allowances" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Recurring allowances</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>
        {live.length === 0 ? "None entered: no allowances are paid." : `${live.length} in force or paused.`} {ALLOWANCE_NOTE}
      </div>
      {mayEnter && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <div>
            <label htmlFor="alw-emp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Employee</label>
            <select id="alw-emp" value={f.employeeId} style={field} onChange={e => { setSaved(""); setF({ ...f, employeeId: e.target.value }) }}>
              <option value="">Choose…</option>
              {empList.map((e: any) => <option key={e.id} value={e.id}>{e.fullName ?? `${e.firstName ?? ""} ${e.lastName ?? ""}`.trim()}</option>)}
            </select>
          </div>
          <div style={{ flex: "1 1 180px" }}>
            <label htmlFor="alw-desc" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Description</label>
            <input id="alw-desc" value={f.description} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setF({ ...f, description: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="alw-amt" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Paid each month</label>
            <input id="alw-amt" inputMode="decimal" value={f.amount} style={{ ...field, width: 110 }} onChange={e => { setSaved(""); setF({ ...f, amount: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="alw-start" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Starts</label>
            <input id="alw-start" type="date" value={f.startDate} style={field} onChange={e => { setSaved(""); setF({ ...f, startDate: e.target.value }) }} />
          </div>
          <div>
            <label htmlFor="alw-end" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Ends (optional)</label>
            <input id="alw-end" type="date" value={f.endDate} style={field} onChange={e => { setSaved(""); setF({ ...f, endDate: e.target.value }) }} />
          </div>
          <div style={{ flex: "1 1 240px" }}>
            <label htmlFor="alw-basis" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>What it rests on</label>
            <input id="alw-basis" value={f.basis} placeholder="e.g. Employment contract, clause 7" style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setF({ ...f, basis: e.target.value }) }} />
          </div>
          <button type="button" aria-label="Enter allowance" disabled={!!problem || add.isPending} onClick={() => add.mutate()}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Enter</button>
        </div>
      )}
      {mayEnter && problem && f.basis.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
      {rows.length > 0 && (
        <table style={{ width: "100%", fontSize: 13, marginTop: 12, borderCollapse: "collapse" }}>
          <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th style={{ padding: "4px 0" }}>Employee</th><th>Allowance</th><th>Each month</th><th>From</th><th>To</th><th>Status</th><th>Rests on</th><th /></tr></thead>
          <tbody>{rows.map(a => (
            <tr key={a.id} style={{ borderTop: "1px solid var(--hf-border-subtle)", opacity: a.status === "CANCELLED" ? 0.6 : 1 }}>
              <td style={{ padding: "5px 0" }}>{a.employeeName}</td><td>{a.description}</td><td>{money(a.amount)}</td><td>{a.startDate}</td><td>{a.endDate ?? "open"}</td>
              <td>{allowanceStatus(a)}</td><td>{a.basis}</td>
              <td>{mayEnter && a.status !== "CANCELLED" && (
                <span style={{ display: "inline-flex", gap: 6 }}>
                  <button type="button" style={small} aria-label={`${a.status === "PAUSED" ? "Resume" : "Pause"} ${a.description}`} onClick={() => setActing({ id: a.id, what: a.status === "PAUSED" ? "resume" : "pause", reason: "" })}>{a.status === "PAUSED" ? "Resume" : "Pause"}</button>
                  <button type="button" style={small} aria-label={`Cancel ${a.description}`} onClick={() => setActing({ id: a.id, what: "cancel", reason: "" })}>Cancel</button>
                </span>)}</td>
            </tr>))}</tbody>
        </table>
      )}
      {acting && (
        <div style={{ display: "flex", gap: 10, alignItems: "flex-end", marginTop: 10, flexWrap: "wrap" }}>
          <div style={{ flex: "1 1 240px" }}>
            <label htmlFor="alw-reason" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason to {acting.what}</label>
            <input id="alw-reason" value={acting.reason} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => setActing({ ...acting, reason: e.target.value })} />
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
