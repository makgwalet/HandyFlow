// Management's responses to one finding: the history, and a form to record a new one (accept, partly accept or disagree).

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { type FindingResp, type UserOption, lbl, inp, cancelBtn, submitBtn, modalOverlay, modalBox } from "./auditShared"
import { POSITIONS, MAX_TEXT, responseProblem, canRespond, type FindingResponseEntry } from "./findingResponse.logic"

const small: React.CSSProperties = { padding: "3px 9px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", fontSize: 10, fontWeight: 600, cursor: "pointer" }

export function FindingResponses({ finding, users, canManage }: { finding: FindingResp; users: UserOption[]; canManage: boolean }) {
  const qc = useQueryClient()
  const [showHistory, setShowHistory] = useState(false)
  const [open, setOpen] = useState(false)
  const [form, setForm] = useState({ position: "ACCEPTED", response: "", responderId: "" })
  const [error, setError] = useState("")
  const nameOf = (id?: string | null) => { const u = users.find(x => x.id === id); return u ? `${u.firstName} ${u.lastName}` : "" }

  const history = useQuery<FindingResponseEntry[]>({
    queryKey: ["ia-finding-responses", finding.id],
    queryFn: async () => (await apiClient.get(`/api/v1/internal-audit/findings/${finding.id}/management-responses`)).data,
    enabled: showHistory,
  })
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/internal-audit/findings/${finding.id}/management-response`, { ...form, responderId: form.responderId || null }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["ia-findings"] }); qc.invalidateQueries({ queryKey: ["ia-finding-responses", finding.id] })
      setOpen(false); setError("")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to record response"),
  })
  const problem = responseProblem(form.position, form.response)

  return (
    <>
      {finding.managementResponse && <p style={{ margin: "0 0 4px", color: "var(--hf-info-text)" }}><strong>Management response:</strong> {finding.managementResponse}</p>}
      <div style={{ display: "flex", gap: 6, alignItems: "center" }}>
        {canManage && canRespond(finding.status) && (
          <button onClick={() => { setForm({ position: "ACCEPTED", response: "", responderId: "" }); setError(""); setOpen(true) }} style={small}>
            {finding.managementResponse ? "Revise Management Response" : "Add Management Response"}
          </button>
        )}
        {finding.managementResponse && <button onClick={() => setShowHistory(v => !v)} style={small}>{showHistory ? "Hide response history" : "Response history"}</button>}
      </div>
      {showHistory && (
        history.isLoading ? <p style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>Loading…</p>
          : history.isError ? <p role="alert" style={{ fontSize: 11, color: "var(--hf-danger-text)" }}>The response history could not be loaded.</p>
          : (
            <ol style={{ listStyle: "none", margin: "8px 0 0", padding: 0, display: "flex", flexDirection: "column", gap: 6 }}>
              {(history.data ?? []).map(h => (
                <li key={h.id} style={{ padding: "8px 12px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12 }}>
                  <div><strong>#{h.revision} {h.positionLabel}</strong>{nameOf(h.responderId) ? ` · from ${nameOf(h.responderId)}` : ""} · {new Date(h.recordedAt).toLocaleString()}</div>
                  <div style={{ color: "var(--hf-text-muted)" }}>{h.response}</div>
                </li>
              ))}
            </ol>
          )
      )}

      {open && (
        <div style={modalOverlay}>
          <div role="dialog" aria-modal="true" style={{ ...modalBox, width: 440 }}>
            <h3 style={{ margin: "0 0 16px", fontSize: 16, fontWeight: 700, color: "var(--hf-text)" }}>Management Response</h3>
            {error && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, marginBottom: 12 }}>{error}</p>}
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}>
                <label htmlFor={`ia-fr-p-${finding.id}`} style={lbl}>Position *</label>
                <select id={`ia-fr-p-${finding.id}`} value={form.position} onChange={e => setForm(f => ({ ...f, position: e.target.value }))} style={inp}>
                  {POSITIONS.map(p => <option key={p.value} value={p.value}>{p.label}</option>)}
                </select>
              </div>
              <div style={{ flex: 1 }}>
                <label htmlFor={`ia-fr-u-${finding.id}`} style={lbl}>Response is from</label>
                <select id={`ia-fr-u-${finding.id}`} value={form.responderId} onChange={e => setForm(f => ({ ...f, responderId: e.target.value }))} style={inp}>
                  <option value="">Not recorded</option>
                  {users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}
                </select>
              </div>
            </div>
            <label htmlFor={`ia-fr-t-${finding.id}`} style={lbl}>The auditee's response *</label>
            <textarea id={`ia-fr-t-${finding.id}`} value={form.response} onChange={e => setForm(f => ({ ...f, response: e.target.value }))} rows={4} maxLength={MAX_TEXT}
              style={{ ...inp, fontFamily: "inherit", resize: "vertical" as const }} />
            {form.position !== "ACCEPTED" && <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: "4px 0 0" }}>Say why management does not fully accept the finding.</p>}
            <div style={{ display: "flex", justifyContent: "flex-end", gap: 10, marginTop: 18 }}>
              <button onClick={() => setOpen(false)} style={cancelBtn}>Cancel</button>
              <button onClick={() => save.mutate()} disabled={!!problem || save.isPending} style={submitBtn}>{save.isPending ? "Saving…" : "Save Response"}</button>
            </div>
          </div>
        </div>
      )}
    </>
  )
}
