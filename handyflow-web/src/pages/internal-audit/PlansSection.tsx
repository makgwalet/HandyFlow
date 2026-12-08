// Annual audit plans: entries by quarter, approval.

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import {
  CalendarRange, Plus, ChevronDown, ChevronUp, CheckCircle2,
} from "lucide-react"
import { type UniverseEntry, type AnnualPlan, type PlanEntry, lbl, inp, cancelBtn, submitBtn, modalOverlay, modalBox } from "./auditShared"
import { PlanEntries } from "./PlanEntries"
import { ENTRY_STATUSES, reasonProblem, reasonRequired, isClosed, canRemoveEntry, changeLabel, entryChangeBody, changesNeedRequest, changeRequestBody, type PlanChange } from "./planChange.logic"
import { PlanChangeRequests } from "./PlanChangeRequests"
import { CapacityPanel } from "./CapacityPanel"
import { StrategyPanel } from "./StrategyPanel"

export function PlansSection({ plans, universe, isLoading, qc }: { plans: AnnualPlan[]; universe: UniverseEntry[]; isLoading: boolean; qc: ReturnType<typeof useQueryClient> }) {
  const [error, setError] = useState("")
  const [expanded, setExpanded] = useState<string | null>(null)
  const [showNewPlan, setShowNewPlan] = useState(false)
  const [planYear, setPlanYear] = useState(new Date().getFullYear() + 1)
  const [showAddEntry, setShowAddEntry] = useState<string | null>(null)
  const [entryForm, setEntryForm] = useState({ universeEntryId: "", plannedQuarter: 1, rationale: "", reason: "" })
  const [changing, setChanging] = useState<{ planId: string; entry: PlanEntry } | null>(null)
  const [changeForm, setChangeForm] = useState({ plannedQuarter: "" as number | string, rationale: "", status: "PLANNED", reason: "" })
  const [historyFor, setHistoryFor] = useState<string | null>(null)
  const statusOf = (planId: string) => plans.find(p => p.id === planId)?.status ?? "DRAFT"
  const history = useQuery<PlanChange[]>({
    queryKey: ["ia-plan-changes", historyFor],
    queryFn: async () => (await apiClient.get(`/api/v1/internal-audit/plans/${historyFor}/changes`)).data,
    enabled: !!historyFor,
  })

  const createPlan = useMutation({
    mutationFn: () => apiClient.post("/api/v1/internal-audit/plans", { planYear }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ia-plans"] }); setShowNewPlan(false); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to create plan"),
  })
  const approvePlan = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason?: string }) => apiClient.post(`/api/v1/internal-audit/plans/${id}/approve`, { reason }),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: ["ia-plans"] }) },
    onError: (e: any, vars) => {
      const code = e.response?.data?.code ?? e.response?.data?.errorCode
      if (code === "SEGREGATION_OF_DUTIES" && !vars.reason) {
        const reason = (window.prompt(`${e.response?.data?.message ?? "You created this plan."}\n\nReason for approving your own plan (10 to 300 characters):`) ?? "").trim()
        if (reason.length >= 10) { approvePlan.mutate({ id: vars.id, reason }); return }
      }
      setError(e.response?.data?.message ?? "Failed to approve plan")
    },
  })
  const refreshPlans = () => { for (const k of ["ia-plans", "ia-plan-changes", "ia-plan-change-requests", "ia-plan-versions"]) qc.invalidateQueries({ queryKey: [k] }) }
  const addEntry = useMutation({
    mutationFn: () => changesNeedRequest(statusOf(showAddEntry!))
      ? apiClient.post(`/api/v1/internal-audit/plans/${showAddEntry}/change-requests`, changeRequestBody("ADD_ENTRY", { ...entryForm }))
      : apiClient.post(`/api/v1/internal-audit/plans/${showAddEntry}/entries`, entryForm),
    onSuccess: () => { refreshPlans(); setShowAddEntry(null); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to add entry"),
  })
  const changeEntry = useMutation({
    mutationFn: () => changesNeedRequest(statusOf(changing!.planId))
      ? apiClient.post(`/api/v1/internal-audit/plans/${changing!.planId}/change-requests`, changeRequestBody("CHANGE_ENTRY", { entryId: changing!.entry.id, ...changeForm }))
      : apiClient.put(`/api/v1/internal-audit/plans/${changing!.planId}/entries/${changing!.entry.id}`, entryChangeBody(changeForm)),
    onSuccess: () => { refreshPlans(); setChanging(null); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to change entry"),
  })
  const removeEntry = useMutation({
    mutationFn: () => apiClient.delete(`/api/v1/internal-audit/plans/${changing!.planId}/entries/${changing!.entry.id}`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["ia-plans"] }); qc.invalidateQueries({ queryKey: ["ia-plan-changes"] }); setChanging(null); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to remove entry"),
  })
  const openChange = (planId: string, entry: PlanEntry) => {
    setChangeForm({ plannedQuarter: entry.plannedQuarter ?? "", rationale: entry.rationale ?? "", status: entry.status, reason: "" })
    setChanging({ planId, entry }); setError("")
  }
  const addReasonProblem = showAddEntry ? reasonProblem(statusOf(showAddEntry), entryForm.reason) : null
  const changeReasonProblem = changing ? reasonProblem(statusOf(changing.planId), changeForm.reason) : null

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "flex-end", marginBottom: 12 }}>
        <button onClick={() => { setPlanYear(new Date().getFullYear() + 1); setShowNewPlan(true); setError("") }}
          style={{ display: "flex", alignItems: "center", gap: 6, padding: "8px 16px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={14} /> New Annual Plan
        </button>
      </div>
      {error && <div style={{ padding: "10px 14px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, color: "var(--hf-danger-text)", fontSize: 13, marginBottom: 14 }}>{error}</div>}

      <StrategyPanel />

      {isLoading ? (
        <div style={{ textAlign: "center", padding: 30, color: "var(--hf-text-faint)" }}>Loading…</div>
      ) : plans.length === 0 ? (
        <div style={{ textAlign: "center", padding: "50px 20px", color: "var(--hf-text-faint)", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12 }}>
          <CalendarRange size={30} style={{ marginBottom: 10, opacity: 0.3 }} />
          No annual plans yet.
        </div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {plans.map(p => (
            <div key={p.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 10 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "14px 16px" }}>
                <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                  <button onClick={() => setExpanded(expanded === p.id ? null : p.id)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}>
                    {expanded === p.id ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
                  </button>
                  <div style={{ fontWeight: 700, fontSize: 15, color: "var(--hf-text)" }}>{p.planYear} Audit Plan</div>
                  <span style={{ fontSize: 11, fontWeight: 700, padding: "3px 10px", borderRadius: 20, background: p.status === "APPROVED" || p.status === "ACTIVE" ? "var(--hf-success-soft-strong)" : "var(--hf-surface-sunken)", color: p.status === "APPROVED" || p.status === "ACTIVE" ? "var(--hf-success-text-strong)" : "var(--hf-text-muted)" }}>{p.status}</span>
                </div>
                {p.status === "DRAFT" && (
                  <button onClick={() => approvePlan.mutate({ id: p.id })} disabled={approvePlan.isPending}
                    style={{ display: "flex", alignItems: "center", gap: 6, padding: "7px 14px", background: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)", border: "1px solid var(--hf-success-border)", borderRadius: 7, fontSize: 12, fontWeight: 600, cursor: "pointer" }}>
                    <CheckCircle2 size={13} /> Approve
                  </button>
                )}
              </div>

              {expanded === p.id && (
                <div style={{ padding: "0 16px 16px" }}>
                  <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10, paddingTop: 12, borderTop: "1px solid var(--hf-border-subtle)" }}>
                    <span style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase" as const }}>Plan Entries — {p.entries.length}</span>
                    {!isClosed(p.status) && <button onClick={() => { setEntryForm({ universeEntryId: "", plannedQuarter: 1, rationale: "", reason: "" }); setShowAddEntry(p.id); setError("") }}
                      style={{ display: "flex", alignItems: "center", gap: 5, padding: "5px 10px", borderRadius: 6, border: "1px solid var(--hf-primary)", background: "var(--hf-info-soft)", color: "var(--hf-primary-text)", fontSize: 11, fontWeight: 600, cursor: "pointer" }}>
                      <Plus size={11} /> Add Entry
                    </button>}
                  </div>
                  <PlanEntries entries={p.entries} onChange={isClosed(p.status) ? undefined : e => openChange(p.id, e)} />
                  {!isClosed(p.status) && p.status !== "DRAFT" && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "8px 0 0" }}>This plan is approved. Adding or changing an entry sends a request that a different approver accepts.</p>}
                  {p.status !== "DRAFT" && <PlanChangeRequests planId={p.id} />}
                  <CapacityPanel year={p.planYear} />
                  <div style={{ marginTop: 14 }}>
                    <button onClick={() => setHistoryFor(historyFor === p.id ? null : p.id)}
                      style={{ background: "none", border: "none", padding: 0, fontSize: 12, fontWeight: 600, color: "var(--hf-primary-text)", cursor: "pointer" }}>
                      {historyFor === p.id ? "Hide change history" : "Show change history"}
                    </button>
                    {historyFor === p.id && (
                      history.isLoading ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Loading…</p>
                        : history.isError ? <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The change history could not be loaded.</p>
                        : !history.data?.length ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No changes recorded yet. History starts from the release that added it.</p>
                        : (
                          <ol style={{ listStyle: "none", margin: "8px 0 0", padding: 0, display: "flex", flexDirection: "column", gap: 6 }}>
                            {history.data.map(c => (
                              <li key={c.id} style={{ padding: "8px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12 }}>
                                <div><strong>#{c.revision} {changeLabel(c.changeType)}</strong>{c.universeEntryName ? ` · ${c.universeEntryName}` : ""} · {new Date(c.changedAt).toLocaleString()}</div>
                                <div style={{ color: "var(--hf-text-muted)" }}>{c.summary}</div>
                                {c.reason && <div style={{ color: "var(--hf-warning-text-strong)", fontStyle: "italic" }}>Reason: {c.reason}</div>}
                              </li>
                            ))}
                          </ol>
                        )
                    )}
                  </div>
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {showNewPlan && (
        <div style={modalOverlay}>
          <div style={{ ...modalBox, width: 360 }}>
            <h3 style={{ margin: "0 0 16px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>New Annual Plan</h3>
            {error && <p style={{ color: "var(--hf-danger-text)", fontSize: 12, marginBottom: 12 }}>{error}</p>}
            <label htmlFor="ia-pla-1" style={lbl}>Plan Year</label>
            <input id="ia-pla-1" type="number" value={planYear} onChange={e => setPlanYear(Number(e.target.value))} style={inp} />
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 20 }}>
              <button onClick={() => setShowNewPlan(false)} style={cancelBtn}>Cancel</button>
              <button onClick={() => createPlan.mutate()} disabled={createPlan.isPending} style={submitBtn}>{createPlan.isPending ? "Creating…" : "Create"}</button>
            </div>
          </div>
        </div>
      )}

      {showAddEntry && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" style={modalBox}>
            <h3 style={{ margin: "0 0 16px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>Add Plan Entry</h3>
            {error && <p style={{ color: "var(--hf-danger-text)", fontSize: 12, marginBottom: 12 }}>{error}</p>}
            <div style={{ marginBottom: 14 }}>
              <label htmlFor="ia-pla-2" style={lbl}>Universe Entry *</label>
              <select id="ia-pla-2" value={entryForm.universeEntryId} onChange={e => setEntryForm(f => ({ ...f, universeEntryId: e.target.value }))} style={inp}>
                <option value="">Select…</option>
                {universe.map(u => <option key={u.id} value={u.id}>{u.name}{u.currentRiskLevel ? ` (${u.currentRiskLevel})` : ""}</option>)}
              </select>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label htmlFor="ia-pla-3" style={lbl}>Planned Quarter</label>
              <select id="ia-pla-3" value={entryForm.plannedQuarter} onChange={e => setEntryForm(f => ({ ...f, plannedQuarter: Number(e.target.value) }))} style={inp}>
                <option value={1}>Q1</option><option value={2}>Q2</option><option value={3}>Q3</option><option value={4}>Q4</option>
              </select>
            </div>
            <div style={{ marginBottom: 18 }}>
              <label htmlFor="ia-pla-4" style={lbl}>Rationale</label>
              <textarea id="ia-pla-4" value={entryForm.rationale} onChange={e => setEntryForm(f => ({ ...f, rationale: e.target.value }))} rows={2}
                placeholder="Why this entry was selected — risk score, regulatory mandate, board request, etc." style={{ ...inp, fontFamily: "inherit", resize: "vertical" as const }} />
            </div>
            {showAddEntry && reasonRequired(statusOf(showAddEntry)) && (
              <div style={{ marginBottom: 18 }}>
                <label htmlFor="ia-pla-5" style={lbl}>Reason for changing an approved plan *</label>
                <textarea id="ia-pla-5" value={entryForm.reason} onChange={e => setEntryForm(f => ({ ...f, reason: e.target.value }))} rows={2} maxLength={300}
                  placeholder="10 to 300 characters. Recorded in the plan's change history." style={{ ...inp, fontFamily: "inherit", resize: "vertical" as const }} />
              </div>
            )}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10 }}>
              <button onClick={() => setShowAddEntry(null)} style={cancelBtn}>Cancel</button>
              <button onClick={() => addEntry.mutate()} disabled={!entryForm.universeEntryId || !!addReasonProblem || addEntry.isPending} style={submitBtn}>
                {addEntry.isPending ? "Sending…" : changesNeedRequest(statusOf(showAddEntry)) ? "Ask for approval" : "Add"}
              </button>
            </div>
          </div>
        </div>
      )}

      {changing && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" style={modalBox}>
            <h3 style={{ margin: "0 0 16px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>Change plan entry: {changing.entry.universeEntryName}</h3>
            {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, marginBottom: 12 }}>{error}</p>}
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}>
                <label htmlFor="ia-plc-1" style={lbl}>Planned quarter</label>
                <select id="ia-plc-1" value={changeForm.plannedQuarter} onChange={e => setChangeForm(f => ({ ...f, plannedQuarter: e.target.value }))} style={inp}>
                  <option value="">No quarter</option><option value={1}>Q1</option><option value={2}>Q2</option><option value={3}>Q3</option><option value={4}>Q4</option>
                </select>
              </div>
              <div style={{ flex: 1 }}>
                <label htmlFor="ia-plc-2" style={lbl}>Status</label>
                <select id="ia-plc-2" value={changeForm.status} onChange={e => setChangeForm(f => ({ ...f, status: e.target.value }))} style={inp}>
                  {ENTRY_STATUSES.map(s => <option key={s.value} value={s.value}>{s.label}</option>)}
                </select>
              </div>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label htmlFor="ia-plc-3" style={lbl}>Rationale</label>
              <textarea id="ia-plc-3" value={changeForm.rationale} onChange={e => setChangeForm(f => ({ ...f, rationale: e.target.value }))} rows={2} style={{ ...inp, fontFamily: "inherit", resize: "vertical" as const }} />
            </div>
            {reasonRequired(statusOf(changing.planId)) && (
              <div style={{ marginBottom: 14 }}>
                <label htmlFor="ia-plc-4" style={lbl}>Reason for changing an approved plan *</label>
                <textarea id="ia-plc-4" value={changeForm.reason} onChange={e => setChangeForm(f => ({ ...f, reason: e.target.value }))} rows={2} maxLength={300}
                  placeholder="10 to 300 characters. Recorded in the plan's change history." style={{ ...inp, fontFamily: "inherit", resize: "vertical" as const }} />
              </div>
            )}
            <div style={{ display: "flex", justifyContent: "space-between", gap: 10 }}>
              <div>
                {canRemoveEntry(statusOf(changing.planId)) && (
                  <button onClick={() => removeEntry.mutate()} disabled={removeEntry.isPending}
                    style={{ ...cancelBtn, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger-border)" }}>Remove from draft</button>
                )}
              </div>
              <div style={{ display: "flex", gap: 10 }}>
                <button onClick={() => setChanging(null)} style={cancelBtn}>Cancel</button>
                <button onClick={() => changeEntry.mutate()} disabled={!!changeReasonProblem || changeEntry.isPending} style={submitBtn}>{changeEntry.isPending ? "Saving…" : changesNeedRequest(statusOf(changing.planId)) ? "Ask for approval" : "Save"}</button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

// ── Engagements Section ──────────────────────────────────────────────────────
