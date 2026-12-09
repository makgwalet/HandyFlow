// Workpapers of an engagement: prepared, reviewed by someone else, locked; with review notes.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { NOTE_STATUS, WP_NEXT, WP_STATUS, wpMoveProblem, wpOpen } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Row { id: string; ref: string; title: string; fsCaption: string | null; status: string; openNotes: number }
interface Note { id: string; seq: number; note: string; status: string; response: string | null }
interface Detail { id: string; ref: string; title: string; body: string; fsCaption: string | null; status: string; notes: Note[] }

export function WorkpaperSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [open, setOpen] = useState<string | null>(null)
  const [f, setF] = useState({ title: "", templateId: "" })
  const list = useQuery<Row[]>({ queryKey: ["ap-wps", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/workpapers`)) ?? [] })
  const methods = useQuery<{ id: string; kind: string; name: string; publishedVersion: number | null }[]>({ queryKey: ["ap-methods"], queryFn: async () => unwrap(await apiClient.get("/api/v1/audit-practice/methodology")) ?? [] })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/workpapers`, { title: f.title.trim(), templateId: f.templateId || null })),
    onSuccess: (d: any) => { setError(null); setF({ title: "", templateId: "" }); qc.invalidateQueries({ queryKey: ["ap-wps", id] }); if (d?.id) setOpen(d.id) }, onError: fail })
  const templates = (methods.data ?? []).filter(m => m.kind === "WORKPAPER" && m.publishedVersion)
  const canChange = manage && wpOpen(status)
  if (open) return <WorkpaperView engagementId={id} id={open} manage={canChange} onBack={() => { setOpen(null); qc.invalidateQueries({ queryKey: ["ap-wps", id] }) }} />
  const rows = list.data ?? []
  return (
    <section>
      <h3 style={h3}>Workpapers</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the workpapers. Please try again.</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No workpapers yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <span><strong>{r.ref}</strong> · {r.title} · {WP_STATUS[r.status]}{r.openNotes ? ` · ${r.openNotes} open note${r.openNotes === 1 ? "" : "s"}` : ""}</span>
          <button style={btn} onClick={() => setOpen(r.id)}>Open {r.ref}</button>
        </div>
      ))}
      {canChange && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Workpaper title" style={{ ...inp, minWidth: 240 }} placeholder="Title, e.g. Debtors lead schedule" value={f.title} onChange={e => setF({ ...f, title: e.target.value })} />
          <select aria-label="Start from template" style={inp} value={f.templateId} onChange={e => setF({ ...f, templateId: e.target.value })}><option value="">Blank workpaper</option>{templates.map(m => <option key={m.id} value={m.id}>{m.name} (version {m.publishedVersion})</option>)}</select>
          <button style={btn} disabled={!f.title.trim() || create.isPending} onClick={() => create.mutate()}>Start workpaper</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>One person prepares, a reviewer on the team (not the preparer) reviews, then it is locked. A locked workpaper cannot be changed.</p>
    </section>
  )
}

function WorkpaperView({ engagementId, id, manage, onBack }: { engagementId: string; id: string; manage: boolean; onBack: () => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [body, setBody] = useState<string | null>(null)
  const [title, setTitle] = useState<string | null>(null)
  const [move, setMove] = useState<{ to: string; note: string } | null>(null)
  const [raise, setRaise] = useState("")
  const [reply, setReply] = useState<{ id: string; text: string } | null>(null)
  const url = `${BASE}/${engagementId}/workpapers/${id}`
  const q = useQuery<Detail>({ queryKey: ["ap-wp", id], queryFn: async () => unwrap(await apiClient.get(url)) })
  const done = () => { setError(null); setMove(null); setReply(null); qc.invalidateQueries({ queryKey: ["ap-wp", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const save = useMutation({ mutationFn: () => apiClient.put(url, { title: (title ?? q.data!.title).trim(), body: body ?? q.data!.body, fsCaption: q.data!.fsCaption, stepId: null }), onSuccess: () => { setBody(null); setTitle(null); done() }, onError: fail })
  const go = useMutation({ mutationFn: () => apiClient.post(`${url}/status`, { status: move!.to, note: move!.note.trim() || null }), onSuccess: () => { setBody(null); done() }, onError: fail })
  const add = useMutation({ mutationFn: () => apiClient.post(`${url}/notes`, { note: raise.trim() }), onSuccess: () => { setRaise(""); done() }, onError: fail })
  const answer = useMutation({ mutationFn: () => apiClient.post(`${url}/notes/${reply!.id}/respond`, { response: reply!.text.trim() }), onSuccess: done, onError: fail })
  const clear = useMutation({ mutationFn: (nid: string) => apiClient.post(`${url}/notes/${nid}/clear`, {}), onSuccess: done, onError: fail })
  const d = q.data
  const draft = d?.status === "DRAFT"
  const openNotes = d?.notes.filter(n => n.status === "OPEN").length ?? 0
  const uncleared = d?.notes.filter(n => n.status !== "CLEARED").length ?? 0
  const problem = move && d ? wpMoveProblem(move.to, body ?? d.body, move.note, openNotes, uncleared) : null
  return (
    <section>
      <button style={btn} onClick={onBack}>Back to the workpapers</button>
      {q.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load this workpaper. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {d && (<>
        <h3 style={h3}>{d.ref} · {WP_STATUS[d.status]}</h3>
        {draft && manage
          ? (<div>
              <input aria-label="Workpaper title" style={{ ...inp, width: "100%", marginBottom: 6 }} value={title ?? d.title} onChange={e => setTitle(e.target.value)} />
              <textarea aria-label="Workpaper text" style={{ ...inp, width: "100%", minHeight: 160 }} value={body ?? d.body} onChange={e => setBody(e.target.value)} />
              <button style={btn} disabled={save.isPending} onClick={() => save.mutate()}>Save workpaper</button>
            </div>)
          : (<div><strong>{d.title}</strong><pre style={{ whiteSpace: "pre-wrap", fontFamily: "inherit", margin: "6px 0" }}>{d.body}</pre></div>)}
        {manage && (WP_NEXT[d.status] ?? []).length > 0 && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 8 }}>
            {WP_NEXT[d.status].map(n => <button key={n.to} style={btn} onClick={() => setMove({ to: n.to, note: "" })}>{n.label}</button>)}
          </div>
        )}
        {move && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6, alignItems: "center" }}>
            {move.to === "DRAFT" && <input aria-label="What needs to change" style={{ ...inp, minWidth: 280 }} placeholder="What needs to change" value={move.note} onChange={e => setMove({ ...move, note: e.target.value })} />}
            <button style={btn} disabled={!!problem || go.isPending} onClick={() => go.mutate()}>Confirm: {WP_NEXT[d.status].find(n => n.to === move.to)?.label}</button>
            <button style={btn} onClick={() => setMove(null)}>Cancel</button>
            {problem && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
          </div>
        )}
        <h3 style={h3}>Review notes</h3>
        {d.notes.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No review notes.</p>}
        {d.notes.map(n => (
          <div key={n.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
            <strong>Note {n.seq}</strong> · {NOTE_STATUS[n.status]} · {n.note}
            {n.response && <div style={{ color: "var(--hf-text-secondary)" }}>Response: {n.response}</div>}
            {manage && n.status === "OPEN" && <> <button style={btn} onClick={() => setReply({ id: n.id, text: "" })}>Respond to note {n.seq}</button></>}
            {manage && n.status === "ANSWERED" && <> <button style={btn} onClick={() => clear.mutate(n.id)}>Clear note {n.seq}</button></>}
            {reply?.id === n.id && (
              <div style={{ display: "flex", gap: 6, marginTop: 4 }}>
                <input aria-label="Response" style={{ ...inp, minWidth: 280 }} value={reply.text} onChange={e => setReply({ ...reply, text: e.target.value })} />
                <button style={btn} disabled={!reply.text.trim() || answer.isPending} onClick={() => answer.mutate()}>Send response</button>
              </div>
            )}
          </div>
        ))}
        {manage && (d.status === "PREPARED" || d.status === "REVIEWED") && (
          <div style={{ display: "flex", gap: 6, marginTop: 8 }}>
            <input aria-label="Review note" style={{ ...inp, minWidth: 320 }} placeholder="Raise a review note" value={raise} onChange={e => setRaise(e.target.value)} />
            <button style={btn} disabled={!raise.trim() || add.isPending} onClick={() => add.mutate()}>Raise note</button>
          </div>
        )}
      </>)}
    </section>
  )
}
