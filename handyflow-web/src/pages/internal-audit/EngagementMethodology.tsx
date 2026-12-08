// The Methodology tab of an engagement: the version it follows and the result for each requirement.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { RequirementEvidence } from "./RequirementEvidence"
import { RequirementSteps } from "./RequirementSteps"
import type { StepLinkRow } from "./methodologyStepLinks.logic"
import { POINTER_NOTE, type EvidenceRow } from "./methodologyEvidence.logic"
import { type EngagementMethodology as View, type VersionRow, OUTCOMES, byStage, noteProblem, noteRequired, outcomeLabel, progressText, stageLabel } from "./methodology.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }

export function EngagementMethodology({ engagementId }: { engagementId: string }) {
  const qc = useQueryClient()
  const canManage = usePermissions(["AUDIT_MANAGE", "AUDIT_ENGAGEMENT_MANAGE"])
  const [error, setError] = useState("")
  const [editing, setEditing] = useState<{ itemId: string; outcome: string; note: string } | null>(null)
  const key = ["ia-eng-methodology", engagementId]
  const base = `/api/v1/internal-audit/engagements/${engagementId}/methodology`
  const q = useQuery<View>({ queryKey: key, queryFn: async () => unwrap<View>(await apiClient.get(base)) })
  const published = useQuery<VersionRow[]>({ queryKey: ["ia-methodology-versions"], queryFn: async () => unwrap<VersionRow[]>(await apiClient.get("/api/v1/internal-audit/methodology")), enabled: !!q.data && !q.data.pinned && canManage })
  // Links to workpapers are an extra: when they cannot be loaded the tab still works without them.
  const evidence = useQuery<EvidenceRow[]>({ queryKey: ["ia-eng-methodology-evidence", engagementId], queryFn: async () => unwrap<EvidenceRow[]>(await apiClient.get(`${base}/evidence`)), enabled: !!q.data?.pinned })
  const stepRows = useQuery<StepLinkRow[]>({ queryKey: ["ia-eng-methodology-step-links", engagementId], queryFn: async () => unwrap<StepLinkRow[]>(await apiClient.get(`${base}/steps`)), enabled: !!q.data?.pinned })
  const setStepLinks = (rows: StepLinkRow[]) => { qc.setQueryData(["ia-eng-methodology-step-links", engagementId], rows); setError("") }
  const linkStep = useMutation({ mutationFn: (p: { itemId: string; stepId: string }) => apiClient.put(`${base}/items/${p.itemId}/steps/${p.stepId}`, {}).then(r => unwrap<StepLinkRow[]>(r)), onSuccess: setStepLinks, onError: (e: any) => setError(errorOf(e, "Could not link the programme step")) })
  const unlinkStep = useMutation({ mutationFn: (p: { itemId: string; stepId: string }) => apiClient.delete(`${base}/items/${p.itemId}/steps/${p.stepId}`).then(r => unwrap<StepLinkRow[]>(r)), onSuccess: setStepLinks, onError: (e: any) => setError(errorOf(e, "Could not unlink the programme step")) })
  const setLinks = (rows: EvidenceRow[]) => { qc.setQueryData(["ia-eng-methodology-evidence", engagementId], rows); setError("") }
  const link = useMutation({ mutationFn: (p: { itemId: string; workpaperId: string }) => apiClient.put(`${base}/items/${p.itemId}/workpapers/${p.workpaperId}`, {}).then(r => unwrap<EvidenceRow[]>(r)), onSuccess: setLinks, onError: (e: any) => setError(errorOf(e, "Could not link the workpaper")) })
  const unlink = useMutation({ mutationFn: (p: { itemId: string; workpaperId: string }) => apiClient.delete(`${base}/items/${p.itemId}/workpapers/${p.workpaperId}`).then(r => unwrap<EvidenceRow[]>(r)), onSuccess: setLinks, onError: (e: any) => setError(errorOf(e, "Could not unlink the workpaper")) })
  const done = (v: View) => { qc.setQueryData(key, v); setError(""); setEditing(null) }
  const fail = (e: any) => setError(errorOf(e, "Could not save"))
  const pin = useMutation({ mutationFn: (versionId: string) => apiClient.put(`${base}/pin`, { versionId }).then(r => unwrap<View>(r)), onSuccess: done, onError: fail })
  const record = useMutation({ mutationFn: (p: { itemId: string; outcome: string | null; note: string }) => apiClient.put(`${base}/items/${p.itemId}`, { outcome: p.outcome, note: p.note.trim() || null }).then(r => unwrap<View>(r)), onSuccess: done, onError: fail })

  if (q.isLoading) return <p style={{ fontSize: 12 }}>Loading…</p>
  if (q.isError || !q.data) return <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The methodology could not be loaded.</p>
  const v = q.data
  const current = (published.data ?? []).find(x => x.status === "PUBLISHED")

  if (!v.pinned || !v.version) return (
    <div style={{ fontSize: 13, display: "grid", gap: 8 }}>
      <span>This engagement does not follow a methodology version yet. It follows the published version automatically when fieldwork is approved to start.</span>
      {error && <span role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12 }}>{error}</span>}
      {canManage && (current
        ? <div><button style={btn} disabled={pin.isPending} onClick={() => pin.mutate(current.id)}>Follow {current.label} ({current.title}) now</button></div>
        : <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No methodology version is published. Publish one in Audit Settings.</span>)}
    </div>
  )

  return (
    <div style={{ display: "grid", gap: 10 }}>
      <div style={{ fontSize: 13 }}><strong>{v.version.label}</strong> {v.version.title}{v.version.status === "RETIRED" ? " (retired; this engagement keeps following it)" : ""}</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{progressText(v.progress)}</div>
      {error && <p role="alert" style={{ margin: 0, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {byStage(v.items).map(g => (
        <div key={g.stage}>
          <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", marginBottom: 4 }}>{stageLabel(g.stage)}</div>
          <div style={{ display: "grid", gap: 6 }}>
            {g.items.map(i => {
              const open = editing?.itemId === i.itemId
              const problem = open && editing ? noteProblem(editing.outcome, editing.note) : null
              return (
                <div key={i.itemId} style={{ padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12 }}>
                  <div style={{ display: "flex", justifyContent: "space-between", gap: 8 }}>
                    <span><strong>{i.reference}</strong> {i.title}{i.standardReference ? <span style={{ color: "var(--hf-text-faint)" }}> ({i.standardReference})</span> : null}</span>
                    <span style={{ fontWeight: 700, color: i.outcome === "DEVIATION" ? "var(--hf-warning-text-strong)" : i.outcome ? "var(--hf-text)" : "var(--hf-text-faint)" }}>{outcomeLabel(i.outcome)}</span>
                  </div>
                  {i.requirement && <div style={{ color: "var(--hf-text-faint)", marginTop: 2 }}>{i.requirement}</div>}
                  {i.note && <div style={{ marginTop: 2 }}>Reason: {i.note} <span style={{ color: "var(--hf-text-faint)" }}>({i.checkedBy}, {i.checkedAt?.slice(0, 10)})</span></div>}
                  {evidence.data && <RequirementEvidence engagementId={engagementId} itemId={i.itemId} rows={evidence.data} canManage={canManage} busy={link.isPending || unlink.isPending}
                    onLink={(itemId, workpaperId) => link.mutate({ itemId, workpaperId })} onUnlink={(itemId, workpaperId) => unlink.mutate({ itemId, workpaperId })} />}
                  {stepRows.data && <RequirementSteps engagementId={engagementId} itemId={i.itemId} rows={stepRows.data} canManage={canManage} busy={linkStep.isPending || unlinkStep.isPending}
                    onLink={(itemId, stepId) => linkStep.mutate({ itemId, stepId })} onUnlink={(itemId, stepId) => unlinkStep.mutate({ itemId, stepId })} />}
                  {canManage && !open && <button style={{ ...btn, marginTop: 4 }} onClick={() => setEditing({ itemId: i.itemId, outcome: i.outcome ?? "DONE", note: i.note ?? "" })}>{i.outcome ? "Change result" : "Record result"}</button>}
                  {open && editing && (
                    <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center", marginTop: 6 }}>
                      <select aria-label={`Result for ${i.reference}`} style={field} value={editing.outcome} onChange={e => setEditing({ ...editing, outcome: e.target.value })}>
                        {OUTCOMES.map(o => <option key={o} value={o}>{outcomeLabel(o)}</option>)}
                      </select>
                      <input aria-label={`Reason for ${i.reference}`} style={{ ...field, flex: 1, minWidth: 180 }} placeholder={noteRequired(editing.outcome) ? "Reason (required)" : "Note (optional)"} value={editing.note} onChange={e => setEditing({ ...editing, note: e.target.value })} />
                      <button style={btn} disabled={!!problem || record.isPending} title={problem ?? undefined} onClick={() => record.mutate({ itemId: i.itemId, outcome: editing.outcome, note: editing.note })}>Save</button>
                      {i.outcome && <button style={btn} disabled={record.isPending} onClick={() => record.mutate({ itemId: i.itemId, outcome: null, note: "" })}>Clear</button>}
                      <button style={btn} onClick={() => setEditing(null)}>Cancel</button>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
        </div>
      ))}
      {evidence.data && <p style={{ margin: 0, fontSize: 11, color: "var(--hf-text-faint)" }}>{POINTER_NOTE}</p>}
      <p style={{ margin: 0, fontSize: 11, color: "var(--hf-text-faint)" }}>Standard references are the company's own mapping. Recording results here is a self-check; it does not certify conformity to any standard, and open requirements do not stop the engagement closing.</p>
    </div>
  )
}
