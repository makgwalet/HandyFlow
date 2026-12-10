// Going-concern and subsequent-events checklists. The firm writes every item; completing one needs a note; nothing is concluded here.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { CHECK_LISTS, CHECK_STATUS } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Item { id: string; ref: string; listKind: string; text: string; itemDate: string | null; status: string; note: string | null }
type Act = { id: string; kind: "resolve" | "reopen"; status: string; text: string }

export function ChecklistSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ listKind: "GOING_CONCERN", text: "", date: "" })
  const [editing, setEditing] = useState<string | null>(null)
  const [a, setA] = useState<Act | null>(null)
  const [hist, setHist] = useState<string | null>(null)
  const q = useQuery<Item[]>({ queryKey: ["ap-check", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/checklists`)) })
  const h = useQuery<{ action: string; note: string | null; at: string }[]>({ queryKey: ["ap-check-hist", id, hist], enabled: !!hist, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/checklists/${hist}/history`)) })
  const done = () => { setError(null); setA(null); setEditing(null); setF({ ...f, text: "", date: "" }); qc.invalidateQueries({ queryKey: ["ap-check", id] }); qc.invalidateQueries({ queryKey: ["ap-check-hist", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const body = () => ({ listKind: f.listKind, text: f.text.trim(), itemDate: f.date || null })
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${id}/checklists/${editing}`, body()) : apiClient.post(`${BASE}/${id}/checklists`, body()), onSuccess: done, onError: fail })
  const act = useMutation({ mutationFn: () => a!.kind === "resolve" ? apiClient.post(`${BASE}/${id}/checklists/${a!.id}/resolve`, { status: a!.status, note: a!.text.trim() })
    : apiClient.post(`${BASE}/${id}/checklists/${a!.id}/reopen`, { reason: a!.text.trim() }), onSuccess: done, onError: fail })
  const items = q.data ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  return (
    <section>
      <h3 style={h3}>Going concern and subsequent events</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the checklists. Please try again.</p>}
      {q.data && items.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No items yet. The firm writes its own.</p>}
      {Object.entries(CHECK_LISTS).map(([kind, label]) => {
        const rows = items.filter(i => i.listKind === kind)
        if (rows.length === 0) return null
        const left = rows.filter(r => r.status === "OPEN").length
        return (
          <div key={kind}>
            <div style={{ fontSize: 13, fontWeight: 600, marginTop: 8 }}>{label} · {left === 0 ? "every item answered" : `${left} of ${rows.length} still open`}</div>
            {rows.map(r => (
              <div key={r.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                <strong>{r.ref}</strong> · {CHECK_STATUS[r.status]}{r.itemDate ? ` · ${r.itemDate}` : ""}
                <div>{r.text}</div>
                {r.note && <div style={{ color: "var(--hf-text-secondary)" }}>Note: {r.note}</div>}
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 3 }}>
                  {open && r.status === "OPEN" && <>
                    <button style={btn} onClick={() => setA({ id: r.id, kind: "resolve", status: "DONE", text: "" })}>Answer {r.ref}</button>
                    <button style={btn} onClick={() => { setEditing(r.id); setF({ listKind: r.listKind, text: r.text, date: r.itemDate ?? "" }) }}>Edit {r.ref}</button></>}
                  {open && r.status !== "OPEN" && <button style={btn} onClick={() => setA({ id: r.id, kind: "reopen", status: "", text: "" })}>Reopen {r.ref}</button>}
                  <button style={btn} onClick={() => setHist(hist === r.id ? null : r.id)}>History of {r.ref}</button>
                </div>
                {a?.id === r.id && (
                  <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
                    {a.kind === "resolve" && <select aria-label="Outcome" style={inp} value={a.status} onChange={e => setA({ ...a, status: e.target.value })}><option value="DONE">Done</option><option value="NOT_NEEDED">Not needed</option></select>}
                    <input aria-label={a.kind === "resolve" ? "Note" : "Reason for reopening"} style={{ ...inp, minWidth: 340 }} placeholder={a.kind === "resolve" ? "What was done, or why not needed" : "Why it is being reopened"} value={a.text} onChange={e => setA({ ...a, text: e.target.value })} />
                    <button style={btn} disabled={!a.text.trim() || act.isPending} onClick={() => act.mutate()}>Save</button>
                    <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
                  </div>
                )}
                {hist === r.id && h.data && h.data.map((e, i) => <div key={i} style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{e.at.slice(0, 10)} · {e.action}{e.note ? ` · ${e.note}` : ""}</div>)}
              </div>
            ))}
          </div>
        )
      })}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <select aria-label="List" style={inp} disabled={!!editing} value={f.listKind} onChange={e => setF({ ...f, listKind: e.target.value })}>{Object.entries(CHECK_LISTS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Item" style={{ ...inp, minWidth: 320 }} placeholder="What must be done or considered" value={f.text} onChange={e => setF({ ...f, text: e.target.value })} />
          <input aria-label="Date" type="date" style={inp} value={f.date} onChange={e => setF({ ...f, date: e.target.value })} />
          <button style={btn} disabled={!f.text.trim() || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Add item"}</button>
          {editing && <button style={btn} onClick={() => { setEditing(null); setF({ ...f, text: "", date: "" }) }}>Cancel entry</button>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The firm writes every item; none is supplied. An item is never deleted: answer it as done or not needed with a note, and reopen it with a reason if that changes. Every change is kept in its history. Nothing here concludes on going concern or on subsequent events.</p>
    </section>
  )
}
