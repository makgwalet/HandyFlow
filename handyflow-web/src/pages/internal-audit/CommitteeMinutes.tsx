// Minutes of a held meeting. Members read; the head of internal audit drafts and approves. Approved minutes are frozen.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { type Minutes, bodyProblem, canApprove, canEdit, statusText, worthShowing } from "./committeeMinutes.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const MUTED = "var(--hf-text-muted)"
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: MUTED }

export function CommitteeMinutes({ meetingId }: { meetingId: string }) {
  const qc = useQueryClient()
  const isHead = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const [draft, setDraft] = useState<string | null>(null)
  const [error, setError] = useState("")
  const key = ["ia-committee-minutes", meetingId]
  const q = useQuery<Minutes>({ queryKey: key, queryFn: async () => unwrap<Minutes>(await apiClient.get(`/api/v1/internal-audit/committee/meetings/${meetingId}/minutes`)) })
  const apply = (m: Minutes) => { qc.setQueryData(key, m); setDraft(null); setError("") }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save")
  const save = useMutation({ mutationFn: (body: string) => apiClient.put(`/api/v1/internal-audit/committee/meetings/${meetingId}/minutes`, { body }).then(r => unwrap<Minutes>(r)), onSuccess: apply, onError: fail })
  const approve = useMutation({ mutationFn: () => apiClient.post(`/api/v1/internal-audit/committee/meetings/${meetingId}/minutes/approve`, {}).then(r => unwrap<Minutes>(r)), onSuccess: apply, onError: fail })
  // Extras stay out of the way when they cannot be loaded.
  if (q.isLoading || q.isError || !q.data || !worthShowing(q.data, isHead)) return null
  const m = q.data
  const editable = canEdit(m, isHead)
  const text = draft ?? m.body ?? ""
  const problem = bodyProblem(text)
  const status = statusText(m)

  return (
    <div>
      <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", marginBottom: 4 }}>Minutes</div>
      {status && <p role="status" style={{ margin: "0 0 6px", fontSize: 12, color: MUTED }}>{status}</p>}
      {error && <p role="alert" style={{ margin: "0 0 6px", fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {editable ? (
        <div style={{ display: "grid", gap: 6 }}>
          <textarea aria-label="Minutes" rows={8} value={text} onChange={e => setDraft(e.target.value)} style={{ padding: 8, fontSize: 13, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", fontFamily: "inherit" }} />
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            <button style={btn} disabled={!!problem || draft === null || save.isPending} title={problem ?? undefined} onClick={() => save.mutate(text)}>{save.isPending ? "Saving…" : "Save draft"}</button>
            {canApprove(m, isHead) && draft === null && (
              <button style={btn} disabled={approve.isPending} onClick={() => { if (window.confirm("Approve these minutes? They cannot be changed afterwards.")) approve.mutate() }}>Approve minutes</button>
            )}
            {draft !== null && canApprove(m, isHead) && <span style={{ fontSize: 12, color: MUTED }}>Save your changes before approving.</span>}
            {problem && draft !== null && <span style={{ fontSize: 12, color: MUTED }}>{problem}</span>}
          </div>
        </div>
      ) : (
        m.exists && <div style={{ whiteSpace: "pre-wrap", fontSize: 13, border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10 }}>{m.body}</div>
      )}
    </div>
  )
}
