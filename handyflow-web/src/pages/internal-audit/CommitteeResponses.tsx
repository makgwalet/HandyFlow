// Acknowledgements and questions on the reports in a meeting pack. Members acknowledge or ask; the head of internal audit answers.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { type Overview, acknowledgedBy, answerProblem, canRespond, hasAcknowledged, questionProblem, questionsFor, standingText } from "./committeeResponses.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const MUTED = "var(--hf-text-muted)"
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: MUTED }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }

interface Props { meetingId: string; meetingStatus: string; pack: { reportId: string; title: string }[] }

export function CommitteeResponses({ meetingId, meetingStatus, pack }: Props) {
  const qc = useQueryClient()
  const isMember = usePermissions(["AUDIT_COMMITTEE_READ"])
  const isHead = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const [ask, setAsk] = useState<Record<string, string>>({})
  const [reply, setReply] = useState<Record<string, string>>({})
  const [error, setError] = useState("")
  const key = ["ia-committee-responses", meetingId]
  const q = useQuery<Overview>({ queryKey: key, queryFn: async () => unwrap<Overview>(await apiClient.get(`/api/v1/internal-audit/committee/meetings/${meetingId}/responses`)) })
  const apply = (o: Overview) => { qc.setQueryData(key, o); setError("") }
  const post = useMutation({
    mutationFn: (p: { path: string; body?: object }) => apiClient.post(`/api/v1/internal-audit/committee/meetings/${meetingId}${p.path}`, p.body ?? {}).then(r => unwrap<Overview>(r)),
    onSuccess: apply,
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save"),
  })
  // Extras stay out of the way when they cannot be loaded.
  if (q.isLoading || q.isError || !q.data || pack.length === 0) return null
  const o = q.data
  const open = canRespond(meetingStatus)
  const stand = isMember ? standingText(o) : null

  return (
    <div>
      <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)", marginBottom: 4 }}>Acknowledgements and questions</div>
      {stand && <p role="status" style={{ margin: "0 0 6px", fontSize: 12, color: MUTED }}>{stand}</p>}
      {error && <p role="alert" style={{ margin: "0 0 6px", fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
      {pack.map(p => {
        const names = acknowledgedBy(o, p.reportId), qs = questionsFor(o, p.reportId)
        return (
          <div key={p.reportId} style={{ padding: "6px 0", borderBottom: "1px solid var(--hf-border-subtle)", display: "grid", gap: 4 }}>
            <strong style={{ fontSize: 13 }}>{p.title}</strong>
            <span style={{ fontSize: 12, color: MUTED }}>{names.length === 0 ? "Not yet acknowledged." : `Acknowledged by ${names.join(", ")}.`}</span>
            {qs.map(r => (
              <div key={r.id} style={{ fontSize: 12, paddingLeft: 8, borderLeft: "2px solid var(--hf-border)" }}>
                <div><strong>{r.name} asked:</strong> {r.body}</div>
                {r.answer ? <div style={{ color: MUTED }}><strong>Answer:</strong> {r.answer}</div> : <div style={{ color: "var(--hf-warning-text-strong)", fontWeight: 600 }}>Waiting for an answer</div>}
                {isHead && !r.answer && (
                  <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                    <input aria-label={`Answer to ${r.name}'s question`} placeholder="Answer" style={{ ...field, flex: 1 }} value={reply[r.id] ?? ""} onChange={e => setReply({ ...reply, [r.id]: e.target.value })} />
                    <button style={btn} disabled={!!answerProblem(reply[r.id] ?? "") || post.isPending} onClick={() => post.mutate({ path: `/responses/${r.id}/answer`, body: { answer: (reply[r.id] ?? "").trim() } })}>Answer</button>
                  </div>
                )}
              </div>
            ))}
            {isMember && open && (
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                {!hasAcknowledged(o, p.reportId) && <button style={btn} disabled={post.isPending} onClick={() => post.mutate({ path: `/reports/${p.reportId}/acknowledge` })}>Acknowledge</button>}
                <input aria-label={`Question about ${p.title}`} placeholder="Ask a question" style={{ ...field, flex: 1, minWidth: 180 }} value={ask[p.reportId] ?? ""} onChange={e => setAsk({ ...ask, [p.reportId]: e.target.value })} />
                <button style={btn} disabled={!!questionProblem(ask[p.reportId] ?? "") || post.isPending} onClick={() => post.mutate({ path: `/reports/${p.reportId}/questions`, body: { question: (ask[p.reportId] ?? "").trim() } }, { onSuccess: () => setAsk({ ...ask, [p.reportId]: "" }) })}>Ask</button>
              </div>
            )}
          </div>
        )
      })}
    </div>
  )
}
