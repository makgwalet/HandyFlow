// Capacity and allocation for one plan year, inside an expanded plan. Planning numbers only: nothing here blocks an over-allocation.

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import type { UserOption } from "./auditShared"
import { StaffingCheck } from "./StaffingCheck"
import { TimePlanVsWorked } from "./TimePlanVsWorked"
import { type CapacityView, MAX_AVAILABLE, MAX_BUDGET, addableUsers, auditorLoadLabel, daysInputProblem, entryLoadLabel, fmtDays, needsAttention, totalsText, warnings } from "./capacity.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const base = "/api/v1/internal-audit/capacity"
const cell: React.CSSProperties = { padding: "5px 8px", textAlign: "left", fontSize: 12, borderBottom: "1px solid var(--hf-border-subtle)", verticalAlign: "top" }
const small: React.CSSProperties = { width: 70, padding: "3px 6px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "3px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }

function DaysEditor({ value, max, emptyOk, label, canEdit, onSave }: { value: number | null; max: number; emptyOk?: boolean; label: string; canEdit: boolean; onSave: (v: number | null) => void }) {
  const [text, setText] = useState(value == null ? "" : String(value))
  const problem = daysInputProblem(text, max, emptyOk)
  const changed = text.trim() !== (value == null ? "" : String(value))
  if (!canEdit) return <span>{fmtDays(value)}</span>
  return (
    <span style={{ display: "inline-flex", gap: 4, alignItems: "center" }}>
      <input aria-label={label} style={small} value={text} onChange={e => setText(e.target.value)} inputMode="decimal" />
      {changed && <button style={btn} disabled={!!problem} title={problem ?? undefined} onClick={() => onSave(text.trim() === "" ? null : Number(text))}>Save</button>}
    </span>
  )
}

export function CapacityPanel({ year }: { year: number }) {
  const qc = useQueryClient()
  const canEdit = usePermissions(["AUDIT_MANAGE", "AUDIT_PLAN_MANAGE"])
  const [open, setOpen] = useState(false)
  const [error, setError] = useState("")
  const [newUser, setNewUser] = useState("")
  const [alloc, setAlloc] = useState<Record<string, { user: string; days: string }>>({})
  const key = ["ia-capacity", year]
  const q = useQuery<CapacityView>({ queryKey: key, queryFn: async () => unwrap<CapacityView>(await apiClient.get(`${base}/${year}`)), enabled: open })
  const users = useQuery<UserOption[]>({
    queryKey: ["ia-users"], enabled: open,
    queryFn: async () => { const r = await apiClient.get("/api/v1/identity/users?size=200"); return r.data?.content ?? r.data },
  })
  const done = (v: CapacityView) => { qc.setQueryData(key, v); setError("") }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save")
  const setAvail = useMutation({ mutationFn: (p: { userId: string; days: number }) => apiClient.put(`${base}/${year}/auditors/${p.userId}`, { availableDays: p.days }).then(r => unwrap<CapacityView>(r)), onSuccess: v => { done(v); setNewUser("") }, onError: fail })
  const setBudget = useMutation({ mutationFn: (p: { entryId: string; days: number | null }) => apiClient.put(`${base}/plan-entries/${p.entryId}/budget`, { budgetDays: p.days }).then(r => unwrap<CapacityView>(r)), onSuccess: done, onError: fail })
  const setAlloc1 = useMutation({ mutationFn: (p: { entryId: string; userId: string; days: number }) => apiClient.put(`${base}/plan-entries/${p.entryId}/allocations/${p.userId}`, { days: p.days }).then(r => unwrap<CapacityView>(r)), onSuccess: (v, p) => { done(v); setAlloc(a => ({ ...a, [p.entryId]: { user: "", days: "" } })) }, onError: fail })

  const v = q.data
  const nameOf = (u: UserOption) => `${u.firstName} ${u.lastName}`.trim()
  return (
    <div style={{ marginTop: 14 }}>
      <button onClick={() => setOpen(!open)} aria-expanded={open} style={{ ...btn, color: "var(--hf-text)" }}>{open ? "Hide" : "Show"} capacity and allocation</button>
      {open && q.isLoading && <p style={{ fontSize: 12 }}>Loading…</p>}
      {open && q.isError && <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Capacity could not be loaded.</p>}
      {open && v && (
        <div style={{ marginTop: 10, display: "grid", gap: 12 }}>
          {error && <p role="alert" style={{ margin: 0, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
          <div style={{ fontSize: 13, fontWeight: 600 }}>{totalsText(v.totals)}</div>
          {warnings(v.totals).map(w => <div key={w} style={{ fontSize: 12, color: "var(--hf-warning-text-strong)" }}>{w}</div>)}
          {!v.planExists && <div style={{ fontSize: 12 }}>There is no plan for {year}.</div>}

          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <caption style={{ textAlign: "left", fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", paddingBottom: 4 }}>Auditors</caption>
            <thead><tr>{["Auditor", "Days available", "Allocated", "Remaining", "Status"].map(h => <th key={h} scope="col" style={{ ...cell, fontWeight: 700 }}>{h}</th>)}</tr></thead>
            <tbody>
              {v.auditors.length === 0 && <tr><td colSpan={5} style={cell}>No auditor has days set for {year}.</td></tr>}
              {v.auditors.map(a => (
                <tr key={a.userId}>
                  <td style={cell}>{a.name}</td>
                  <td style={cell}><DaysEditor key={`${a.userId}-${a.availableDays}`} value={a.availableDays} max={MAX_AVAILABLE} label={`Days available for ${a.name}`} canEdit={canEdit} onSave={d => d != null && setAvail.mutate({ userId: a.userId, days: d })} /></td>
                  <td style={cell}>{fmtDays(a.allocatedDays)}</td>
                  <td style={cell}>{fmtDays(a.remainingDays)}</td>
                  <td style={{ ...cell, color: needsAttention(a.load) ? "var(--hf-warning-text-strong)" : undefined, fontWeight: needsAttention(a.load) ? 700 : 400 }}>{auditorLoadLabel(a.load)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {canEdit && (
            <div style={{ display: "flex", gap: 6, alignItems: "center", fontSize: 12 }}>
              <select aria-label="Add an auditor" value={newUser} onChange={e => setNewUser(e.target.value)} style={{ ...small, width: 200 }}>
                <option value="">Add an auditor…</option>
                {addableUsers(users.data ?? [], v).map(u => <option key={u.id} value={u.id}>{nameOf(u)}</option>)}
              </select>
              <button style={btn} disabled={!newUser || setAvail.isPending} onClick={() => setAvail.mutate({ userId: newUser, days: 0 })}>Add with 0 days</button>
            </div>
          )}

          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <caption style={{ textAlign: "left", fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", paddingBottom: 4 }}>Plan entries</caption>
            <thead><tr>{["Area", "Quarter", "Budget days", "Allocated", "Who", "Status"].map(h => <th key={h} scope="col" style={{ ...cell, fontWeight: 700 }}>{h}</th>)}</tr></thead>
            <tbody>
              {v.entries.length === 0 && <tr><td colSpan={6} style={cell}>The plan has no entries.</td></tr>}
              {v.entries.map(e => {
                const f = alloc[e.entryId] ?? { user: "", days: "" }
                const problem = f.days ? daysInputProblem(f.days, MAX_AVAILABLE) : null
                return (
                  <tr key={e.entryId}>
                    <td style={cell}>{e.area}</td>
                    <td style={cell}>{e.quarter ? `Q${e.quarter}` : "-"}</td>
                    <td style={cell}><DaysEditor key={`${e.entryId}-${e.budgetDays}`} value={e.budgetDays} max={MAX_BUDGET} emptyOk label={`Budget days for ${e.area}`} canEdit={canEdit} onSave={d => setBudget.mutate({ entryId: e.entryId, days: d })} /></td>
                    <td style={cell}>{fmtDays(e.allocatedDays)}</td>
                    <td style={cell}>
                      {e.allocations.map(a => (
                        <div key={a.userId}>{a.name}: {fmtDays(a.days)}{canEdit && <button aria-label={`Remove ${a.name} from ${e.area}`} style={{ ...btn, marginLeft: 6, padding: "0 6px" }} onClick={() => setAlloc1.mutate({ entryId: e.entryId, userId: a.userId, days: 0 })}>Remove</button>}</div>
                      ))}
                      {canEdit && (
                        <div style={{ display: "flex", gap: 4, marginTop: 4 }}>
                          <select aria-label={`Allocate an auditor to ${e.area}`} value={f.user} onChange={ev => setAlloc(s => ({ ...s, [e.entryId]: { ...f, user: ev.target.value } }))} style={{ ...small, width: 150 }}>
                            <option value="">Allocate…</option>
                            {(users.data ?? []).map(u => <option key={u.id} value={u.id}>{nameOf(u)}</option>)}
                          </select>
                          <input aria-label={`Days for ${e.area}`} placeholder="days" style={{ ...small, width: 56 }} value={f.days} onChange={ev => setAlloc(s => ({ ...s, [e.entryId]: { ...f, days: ev.target.value } }))} />
                          <button style={btn} disabled={!f.user || !f.days || !!problem || setAlloc1.isPending} title={problem ?? undefined} onClick={() => setAlloc1.mutate({ entryId: e.entryId, userId: f.user, days: Number(f.days) })}>Allocate</button>
                        </div>
                      )}
                    </td>
                    <td style={{ ...cell, color: needsAttention(e.load) ? "var(--hf-warning-text-strong)" : undefined, fontWeight: needsAttention(e.load) ? 700 : 400 }}>{entryLoadLabel(e.load)}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
          <StaffingCheck year={year} />
          <TimePlanVsWorked year={year} />
          <p style={{ margin: 0, fontSize: 11, color: "var(--hf-text-faint)" }}>These are planning numbers. They are not tied to time spent, and the check above only compares names with engagement assignments. Nothing stops an auditor being allocated more days than they have.</p>
        </div>
      )}
    </div>
  )
}
