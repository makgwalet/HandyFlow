// Management representation letters: the firm writes the text; here it is versioned, sent and answered. Nothing is drafted for the firm.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { REP_STATUS, repReceivedProblem } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const today = () => new Date().toISOString().slice(0, 10)

interface Rep { id: string; version: number; body: string; status: string; requestedOn: string | null; signedOn: string | null; signedByName: string | null; signedByTitle: string | null; signedReference: string | null; declinedReason: string | null }
type Act = { id: string; kind: "request" | "received" | "declined"; date: string; name: string; title: string; ref: string; reason: string }

export function RepresentationSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [text, setText] = useState("")
  const [editing, setEditing] = useState<string | null>(null)
  const [a, setA] = useState<Act | null>(null)
  const q = useQuery<Rep[]>({ queryKey: ["ap-rep", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/representations`)) })
  const done = () => { setError(null); setA(null); setEditing(null); setText(""); qc.invalidateQueries({ queryKey: ["ap-rep", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${id}/representations/${editing}`, { body: text.trim() }) : apiClient.post(`${BASE}/${id}/representations`, { body: text.trim() }), onSuccess: done, onError: fail })
  const remove = useMutation({ mutationFn: (rid: string) => apiClient.delete(`${BASE}/${id}/representations/${rid}`), onSuccess: done, onError: fail })
  const act = useMutation({ mutationFn: () => {
    const u = `${BASE}/${id}/representations/${a!.id}`
    if (a!.kind === "request") return apiClient.post(`${u}/request`, { requestedOn: a!.date })
    if (a!.kind === "received") return apiClient.post(`${u}/received`, { signedOn: a!.date, signedByName: a!.name.trim(), signedByTitle: a!.title.trim() || null, signedReference: a!.ref.trim() || null })
    return apiClient.post(`${u}/declined`, { reason: a!.reason.trim() })
  }, onSuccess: done, onError: fail })
  const rows = q.data ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const inProgress = rows.some(r => r.status === "DRAFT" || r.status === "REQUESTED")
  const sent = (rid: string) => rows.find(r => r.id === rid)?.requestedOn ?? null
  const actProblem = a ? (a.kind === "received" ? repReceivedProblem(a.date, a.name, sent(a.id)) : a.kind === "declined" ? (a.reason.trim() ? null : "Record what management said.") : (a.date ? null : "Give the date it was sent.")) : null
  return (
    <section>
      <h3 style={h3}>Management representation letters</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the letters. Please try again.</p>}
      {q.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No representation letter yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>Version {r.version}</strong> · {REP_STATUS[r.status]}
          {r.requestedOn ? ` · sent ${r.requestedOn}` : ""}
          {r.signedOn ? ` · signed ${r.signedOn} by ${r.signedByName}${r.signedByTitle ? `, ${r.signedByTitle}` : ""}${r.signedReference ? ` (${r.signedReference})` : ""}` : ""}
          <div style={{ whiteSpace: "pre-wrap", color: "var(--hf-text-secondary)" }}>{r.body}</div>
          {r.declinedReason && <div>Management said: {r.declinedReason}</div>}
          {open && r.status === "DRAFT" && (
            <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
              <button style={btn} onClick={() => { setEditing(r.id); setText(r.body) }}>Edit version {r.version}</button>
              <button style={btn} onClick={() => setA({ id: r.id, kind: "request", date: today(), name: "", title: "", ref: "", reason: "" })}>Mark version {r.version} as sent</button>
              <button style={btn} onClick={() => remove.mutate(r.id)}>Remove version {r.version}</button>
            </div>
          )}
          {open && r.status === "REQUESTED" && (
            <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
              <button style={btn} onClick={() => setA({ id: r.id, kind: "received", date: today(), name: "", title: "", ref: "", reason: "" })}>Record version {r.version} signed</button>
              <button style={btn} onClick={() => setA({ id: r.id, kind: "declined", date: "", name: "", title: "", ref: "", reason: "" })}>Record version {r.version} declined</button>
            </div>
          )}
          {a?.id === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              {a.kind !== "declined" && <input aria-label={a.kind === "request" ? "Date sent" : "Date signed"} type="date" style={inp} value={a.date} onChange={e => setA({ ...a, date: e.target.value })} />}
              {a.kind === "received" && <>
                <input aria-label="Signed by" style={inp} placeholder="Who signed" value={a.name} onChange={e => setA({ ...a, name: e.target.value })} />
                <input aria-label="Title" style={inp} placeholder="Title (optional)" value={a.title} onChange={e => setA({ ...a, title: e.target.value })} />
                <input aria-label="Reference" style={inp} placeholder="Reference (optional)" value={a.ref} onChange={e => setA({ ...a, ref: e.target.value })} />
              </>}
              {a.kind === "declined" && <input aria-label="What management said" style={{ ...inp, minWidth: 340 }} placeholder="What management said" value={a.reason} onChange={e => setA({ ...a, reason: e.target.value })} />}
              <button style={btn} disabled={!!actProblem || act.isPending} onClick={() => act.mutate()}>Save</button>
              <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
              {actProblem && (a.name || a.reason) && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{actProblem}</span>}
            </div>
          )}
        </div>
      ))}
      {open && (editing || !inProgress) && (
        <div style={{ marginTop: 10, display: "flex", flexDirection: "column", gap: 6, maxWidth: 640 }}>
          <textarea aria-label="Letter text" rows={6} style={inp} placeholder="The firm's own wording" value={text} onChange={e => setText(e.target.value)} />
          <div style={{ display: "flex", gap: 6 }}>
            <button style={btn} disabled={!text.trim() || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Save as draft"}</button>
            {editing && <button style={btn} onClick={() => { setEditing(null); setText("") }}>Cancel entry</button>}
          </div>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The wording is the firm's own; nothing is supplied here. Once marked as sent, the text is fixed and a change needs a new version. Management's signature or refusal is recorded as it happened, and cannot be edited afterwards.</p>
    </section>
  )
}
