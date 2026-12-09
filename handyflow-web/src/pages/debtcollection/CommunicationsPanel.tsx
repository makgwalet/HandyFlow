// src/pages/debtcollection/CommunicationsPanel.tsx
// Case communications: the unified timeline (messages, contact log, promise events) and a policy-gated send form.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { CHANNEL_LABEL, PURPOSE_LABEL, STATUS_LABEL, sendProblem, outcomeMessage } from "./comms.logic"

const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const fmtDT = (d: any) => d ? new Date(d).toLocaleString("en-ZA", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) : "—"
const inp: React.CSSProperties = { width: "100%", padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 12, boxSizing: "border-box", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const BASE = "/api/v1/debtcollection"
const EMPTY = { channel: "", purpose: "", templateCode: "", subject: "", body: "" }

export default function CommunicationsPanel({ caseId, canManage, onChanged }: { caseId: string; canManage: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const [adding, setAdding] = useState(false)
  const [form, setForm] = useState({ ...EMPTY })
  const [result, setResult] = useState<{ ok: boolean; text: string } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const key = ["dc-timeline", caseId]
  const { data: timeline = [] } = useQuery<any[]>({ queryKey: key, queryFn: async () => unwrap(await apiClient.get(`${BASE}/cases/${caseId}/timeline`)) })
  const { data: channels = [] } = useQuery<any[]>({ queryKey: ["dc-channels"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/communication-channels`)), enabled: adding })
  const { data: templates = [] } = useQuery<any[]>({ queryKey: ["dc-templates"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/communication-templates`)), enabled: adding })

  const send = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/cases/${caseId}/communications`, {
      channel: form.channel, purpose: form.purpose,
      templateCode: form.templateCode || null, subject: form.templateCode ? null : (form.subject.trim() || null),
      body: form.templateCode ? null : form.body.trim(),
    }),
    onSuccess: (r: any) => {
      setError(null)
      const o = outcomeMessage(r.data?.data ?? r.data ?? {})
      setResult(o)
      qc.invalidateQueries({ queryKey: key }); onChanged?.()
      if (o.ok) { setAdding(false); setForm({ ...EMPTY }) }
    },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again."),
  })

  const problem = sendProblem(form)
  const usable = channels.filter(c => c.channel === "SMS" || c.channel === "EMAIL")
  const chosen = channels.find(c => c.channel === form.channel)
  const forChannel = templates.filter(t => !form.channel || t.channel === form.channel)

  return (
    <div style={{ marginBottom: 18, paddingTop: 14, borderTop: "1px solid var(--hf-border)" }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 10 }}>
        <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 700, textTransform: "uppercase", letterSpacing: "0.06em" }}>Communications</div>
        {canManage && <button onClick={() => { setAdding(a => !a); setResult(null) }} style={{ fontSize: 11, color: "var(--hf-orange-text-strong)", background: "none", border: "none", cursor: "pointer", fontWeight: 600 }}>{adding ? "Cancel" : "+ Send message"}</button>}
      </div>

      {result && <div role="status" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: result.ok ? "var(--hf-text-secondary)" : "var(--hf-danger-text)", background: result.ok ? "var(--hf-surface)" : "var(--hf-danger-soft)" }}>{result.text}</div>}
      {error && <div role="alert" style={{ padding: "7px 10px", marginBottom: 8, borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", background: "var(--hf-danger-soft)" }}>{error}</div>}

      {adding && (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, marginBottom: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 8, marginBottom: 8 }}>
            <select aria-label="Channel" value={form.channel} onChange={e => setForm(f => ({ ...f, channel: e.target.value, templateCode: "" }))} style={inp}>
              <option value="">Send by…</option>
              {usable.map(c => <option key={c.channel} value={c.channel} disabled={!c.enabled}>{CHANNEL_LABEL[c.channel] ?? c.channel}{c.enabled ? "" : " (unavailable)"}</option>)}
            </select>
            <select aria-label="Purpose" value={form.purpose} onChange={e => setForm(f => ({ ...f, purpose: e.target.value }))} style={inp}>
              <option value="">What is it for…</option>
              {Object.entries(PURPOSE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <select aria-label="Template" value={form.templateCode} onChange={e => setForm(f => ({ ...f, templateCode: e.target.value }))} style={inp}>
              <option value="">Write my own</option>
              {forChannel.map(t => <option key={t.code} value={t.code}>{t.code} (v{t.templateVersion})</option>)}
            </select>
          </div>
          {chosen && !chosen.enabled && <div style={{ fontSize: 11, color: "var(--hf-danger-text)", marginBottom: 6 }}>{chosen.reason}</div>}
          {!form.templateCode && (
            <>
              {form.channel === "EMAIL" && <input aria-label="Subject" placeholder="Subject" value={form.subject} onChange={e => setForm(f => ({ ...f, subject: e.target.value }))} style={{ ...inp, marginBottom: 8 }} />}
              <textarea aria-label="Message" rows={3} placeholder="Message to the debtor" value={form.body} onChange={e => setForm(f => ({ ...f, body: e.target.value }))} style={{ ...inp, resize: "vertical", marginBottom: 8 }} />
            </>
          )}
          <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>Contact hours, opt-outs and case status are checked before anything is sent.</div>
          {problem && <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 6 }}>{problem}</div>}
          <button style={btn} disabled={!!problem || send.isPending} onClick={() => send.mutate()}>{send.isPending ? "Sending…" : "Send"}</button>
        </div>
      )}

      {timeline.length === 0 ? (
        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Nothing recorded on this case yet.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
          {timeline.map((e, i) => (
            <div key={e.refId ?? i} style={{ display: "flex", gap: 10, fontSize: 12, padding: "6px 10px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7 }}>
              <span style={{ color: "var(--hf-text-muted)", minWidth: 96 }}>{fmtDT(e.at)}</span>
              <span style={{ minWidth: 70, fontWeight: 600 }}>{e.channel ? (CHANNEL_LABEL[e.channel] ?? e.channel) : e.kind}{e.direction === "INBOUND" ? " ←" : ""}</span>
              <span style={{ flex: 1, color: "var(--hf-text-secondary)" }}>{e.summary}</span>
              {e.status && <span style={{ fontWeight: 700 }}>{STATUS_LABEL[e.status] ?? e.status}</span>}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
