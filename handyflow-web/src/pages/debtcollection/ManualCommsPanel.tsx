// Records what the system did not send itself: a debtor's reply, a letter staff posted, and whether that letter arrived or came back.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { DISPATCH_METHODS, EMPTY_LETTER, EMPTY_REPLY, LETTER_PURPOSES, REPLY_CHANNELS, letterProblem, lettersAwaitingResult, replyProblem, trackingHint, type TimelineRow } from "./manualcomms.logic"

const BASE = "/api/v1/debtcollection"
const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const inp: React.CSSProperties = { width: "100%", padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const link: React.CSSProperties = { fontSize: 11, color: "var(--hf-orange-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }

export default function ManualCommsPanel({ caseId, canManage, onChanged }: { caseId: string; canManage: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const [mode, setMode] = useState<"" | "reply" | "letter">("")
  const [reply, setReply] = useState({ ...EMPTY_REPLY })
  const [letter, setLetter] = useState({ ...EMPTY_LETTER })
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const key = ["dc-timeline", caseId]
  const timeline = useQuery<TimelineRow[]>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/timeline`)), enabled: canManage })
  const waiting = lettersAwaitingResult(timeline.data ?? [])

  const done = (text: string) => { setError(null); setMessage(text); setMode(""); qc.invalidateQueries({ queryKey: key }); onChanged?.() }
  const fail = (e: any) => { setMessage(null); setError(e?.response?.data?.message ?? "Could not save. Please try again.") }
  const saveReply = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/communications/inbound`, { channel: reply.channel, from: reply.from.trim(), body: reply.body.trim() }),
    onSuccess: () => { setReply({ ...EMPTY_REPLY }); done("Reply recorded. If it asked not to be contacted, the register was updated and a review item was raised.") }, onError: fail,
  })
  const saveLetter = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/communications/letters`, {
      purpose: letter.purpose, postalAddress: letter.postalAddress.trim(), subject: letter.subject.trim(), summary: letter.summary.trim() || null,
      dispatchMethod: letter.dispatchMethod, trackingReference: letter.trackingReference.trim() || null,
    }),
    onSuccess: () => { setLetter({ ...EMPTY_LETTER }); done("Letter recorded.") }, onError: fail,
  })
  const result = useMutation({ mutationFn: (v: { id: string; status: "DELIVERED" | "RETURNED" }) => apiClient.post(`${BASE}/communications/${v.id}/delivery-status`, { status: v.status }), onSuccess: () => done("Letter updated."), onError: fail })

  if (!canManage) return null
  const rp = replyProblem(reply), lp = letterProblem(letter), hint = trackingHint(letter)

  return (
    <div style={{ marginBottom: 18 }}>
      <div style={{ display: "flex", gap: 14, alignItems: "center", marginBottom: 8 }}>
        <button style={link} onClick={() => { setMode(mode === "reply" ? "" : "reply"); setMessage(null) }}>{mode === "reply" ? "Cancel" : "+ Record a reply"}</button>
        <button style={link} onClick={() => { setMode(mode === "letter" ? "" : "letter"); setMessage(null) }}>{mode === "letter" ? "Cancel" : "+ Record a posted letter"}</button>
      </div>
      {message && <div role="status" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, background: "var(--hf-surface)" }}>{message}</div>}
      {error && <div role="alert" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {mode === "reply" && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 2fr", gap: 8, marginBottom: 8 }}>
            <select aria-label="Reply channel" value={reply.channel} onChange={e => setReply(f => ({ ...f, channel: e.target.value }))} style={inp}>{REPLY_CHANNELS.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}</select>
            <input aria-label="Reply from" placeholder="From (number or email)" value={reply.from} onChange={e => setReply(f => ({ ...f, from: e.target.value }))} style={inp} />
          </div>
          <textarea aria-label="What the debtor said" rows={3} placeholder="What the debtor said" value={reply.body} onChange={e => setReply(f => ({ ...f, body: e.target.value }))} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
          {rp && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{rp}</div>}
          <button style={btn} disabled={!!rp || saveReply.isPending} onClick={() => saveReply.mutate()}>Save reply</button>
        </div>
      )}

      {mode === "letter" && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 8, marginBottom: 8 }}>
            <select aria-label="Letter purpose" value={letter.purpose} onChange={e => setLetter(f => ({ ...f, purpose: e.target.value }))} style={inp}>{LETTER_PURPOSES.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}</select>
            <select aria-label="Sent by" value={letter.dispatchMethod} onChange={e => setLetter(f => ({ ...f, dispatchMethod: e.target.value }))} style={inp}>{DISPATCH_METHODS.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}</select>
          </div>
          <input aria-label="Postal address" placeholder="Address it was sent to" value={letter.postalAddress} onChange={e => setLetter(f => ({ ...f, postalAddress: e.target.value }))} style={{ ...inp, marginBottom: 8 }} />
          <input aria-label="Letter subject" placeholder="Subject" value={letter.subject} onChange={e => setLetter(f => ({ ...f, subject: e.target.value }))} style={{ ...inp, marginBottom: 8 }} />
          <input aria-label="Tracking reference" placeholder="Tracking reference (optional)" value={letter.trackingReference} onChange={e => setLetter(f => ({ ...f, trackingReference: e.target.value }))} style={{ ...inp, marginBottom: 8 }} />
          <textarea aria-label="Letter summary" rows={2} placeholder="Short summary (optional)" value={letter.summary} onChange={e => setLetter(f => ({ ...f, summary: e.target.value }))} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
          {lp && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{lp}</div>}
          {!lp && hint && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{hint}</div>}
          <button style={btn} disabled={!!lp || saveLetter.isPending} onClick={() => saveLetter.mutate()}>Save letter</button>
        </div>
      )}

      {waiting.length > 0 && (
        <div style={{ fontSize: 12 }}>
          <div style={{ fontWeight: 700, marginBottom: 4 }}>Letters waiting for a result</div>
          {waiting.map(w => (
            <div key={w.refId!} style={{ display: "flex", gap: 8, alignItems: "center", padding: "4px 0" }}>
              <span style={{ flex: 1 }}>{w.summary}</span>
              <button style={btn} disabled={result.isPending} onClick={() => result.mutate({ id: w.refId!, status: "DELIVERED" })}>Delivered</button>
              <button style={btn} disabled={result.isPending} onClick={() => result.mutate({ id: w.refId!, status: "RETURNED" })}>Returned</button>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
