// Engagement quality review: the quality reviewer raises points, the team answers, the reviewer clears them and signs off.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { EQR_STATUS } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Overview { hasReviewer: boolean; isReviewer: boolean; points: { id: string; ref: string; point: string; status: string; response: string | null }[]; signoff: { scopeNote: string; signedAt: string } | null }

export function QualityReviewSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [point, setPoint] = useState("")
  const [answer, setAnswer] = useState<{ id: string; text: string } | null>(null)
  const [scope, setScope] = useState("")
  const q = useQuery<Overview>({ queryKey: ["ap-eqr", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/quality-review`)) })
  const done = () => { setError(null); setPoint(""); setAnswer(null); setScope(""); qc.invalidateQueries({ queryKey: ["ap-eqr", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const post = useMutation({ mutationFn: (v: { path: string; body?: any }) => apiClient.post(`${BASE}/${id}/quality-review/${v.path}`, v.body ?? {}), onSuccess: done, onError: fail })
  const o = q.data
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status) && !o?.signoff
  const notCleared = (o?.points ?? []).filter(p => p.status !== "CLEARED").length
  return (
    <section>
      <h3 style={h3}>Engagement quality review</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the quality review. Please try again.</p>}
      {o && !o.hasReviewer && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No quality reviewer is on the engagement team. Add one in the team list first.</p>}
      {o?.signoff && <p style={{ fontSize: 13 }}>Signed off by the quality reviewer on {o.signoff.signedAt.slice(0, 10)}. Reviewed: {o.signoff.scopeNote}</p>}
      {o && o.points.length === 0 && o.hasReviewer && !o.signoff && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No points raised.</p>}
      {o && o.points.map(p => (
        <div key={p.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{p.ref}</strong> · {EQR_STATUS[p.status]}
          <div>{p.point}</div>
          {p.response && <div style={{ color: "var(--hf-text-secondary)" }}>Team's response: {p.response}</div>}
          <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
            {open && !o.isReviewer && p.status === "OPEN" && <button style={btn} onClick={() => setAnswer({ id: p.id, text: "" })}>Answer {p.ref}</button>}
            {open && o.isReviewer && p.status === "ANSWERED" && <>
              <button style={btn} onClick={() => post.mutate({ path: `points/${p.id}/clear` })}>Clear {p.ref}</button>
              <button style={btn} onClick={() => post.mutate({ path: `points/${p.id}/send-back` })}>Send {p.ref} back</button></>}
          </div>
          {answer?.id === p.id && (
            <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
              <input aria-label="Response" style={{ ...inp, minWidth: 340 }} placeholder="The team's response" value={answer.text} onChange={e => setAnswer({ ...answer, text: e.target.value })} />
              <button style={btn} disabled={!answer.text.trim() || post.isPending} onClick={() => post.mutate({ path: `points/${p.id}/answer`, body: { text: answer.text.trim() } })}>Save</button>
              <button style={btn} onClick={() => setAnswer(null)}>Cancel entry</button>
            </div>
          )}
        </div>
      ))}
      {open && o?.isReviewer && (
        <div style={{ marginTop: 10, display: "flex", flexDirection: "column", gap: 8, maxWidth: 640 }}>
          <div style={{ display: "flex", gap: 6 }}>
            <input aria-label="New point" style={{ ...inp, flex: 1 }} placeholder="A point for the team" value={point} onChange={e => setPoint(e.target.value)} />
            <button style={btn} disabled={!point.trim() || post.isPending} onClick={() => post.mutate({ path: "points", body: { text: point.trim() } })}>Raise point</button>
          </div>
          <div style={{ display: "flex", gap: 6 }}>
            <input aria-label="What was reviewed" style={{ ...inp, flex: 1 }} placeholder="What you reviewed" value={scope} onChange={e => setScope(e.target.value)} />
            <button style={btn} disabled={notCleared > 0 || !scope.trim() || post.isPending} onClick={() => post.mutate({ path: "sign-off", body: { text: scope.trim() } })}>Sign off review</button>
          </div>
          {notCleared > 0 && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{notCleared} {notCleared === 1 ? "point is" : "points are"} not cleared yet.</span>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The reviewer is the engagement's quality reviewer from the team list. Only the reviewer raises, clears and signs; the team answers. Points are never deleted or rewritten, and after sign-off nothing here changes. This records the review; it does not say whether one is required.</p>
    </section>
  )
}
