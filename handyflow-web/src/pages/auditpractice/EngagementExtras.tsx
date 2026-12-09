// Engagement letter and time/budget sections of the engagement screen.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { canEditLetter, hoursProblem, letterStatusLabel, usedLabel } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Letter { id: string; version: number; body: string; status: string; signedOn: string | null; signedByName: string | null; signedByTitle: string | null; signedReference: string | null }
interface Entry { id: string; userName: string; workDate: string; hours: number; description: string | null; billable: boolean }
interface Summary { budgetHours: number | null; budgetFee: number | null; hoursLogged: number; billableHours: number; usedPercent: number | null; byPerson: { userId: string; userName: string; hours: number }[]; entries: Entry[] }

export function LettersSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [text, setText] = useState("")
  const [edit, setEdit] = useState<{ id: string; body: string } | null>(null)
  const [sign, setSign] = useState({ signedOn: "", signedByName: "", signedReference: "" })
  const q = useQuery<Letter[]>({ queryKey: ["ap-letters", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/letters`)) ?? [] })
  const done = () => { setError(null); setEdit(null); qc.invalidateQueries({ queryKey: ["ap-letters", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/letters`, { body: text }), onSuccess: () => { setText(""); done() }, onError: fail })
  const save = useMutation({ mutationFn: (v: { id: string; body: string }) => apiClient.put(`${BASE}/${id}/letters/${v.id}`, { body: v.body }), onSuccess: done, onError: fail })
  const drop = useMutation({ mutationFn: (lid: string) => apiClient.delete(`${BASE}/${id}/letters/${lid}`), onSuccess: done, onError: fail })
  const issue = useMutation({ mutationFn: (lid: string) => apiClient.post(`${BASE}/${id}/letters/${lid}/issue`, {}), onSuccess: done, onError: fail })
  const signed = useMutation({ mutationFn: (lid: string) => apiClient.post(`${BASE}/${id}/letters/${lid}/signed`, sign), onSuccess: done, onError: fail })
  const list = q.data ?? []
  const open = list.some(l => l.status === "DRAFT" || l.status === "ISSUED")
  const running = ["ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  return (
    <div>
      <h3 style={h3}>Engagement letter</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the letters. Please try again.</p>}
      {q.data && list.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No letter yet.</p>}
      {list.map(l => (
        <div key={l.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>Version {l.version}</strong> · {letterStatusLabel(l.status)}{l.signedOn ? ` · signed ${l.signedOn} by ${l.signedByName}${l.signedByTitle ? `, ${l.signedByTitle}` : ""}${l.signedReference ? ` (${l.signedReference})` : ""}` : ""}
          {edit?.id === l.id
            ? <textarea aria-label="Letter text" style={{ ...inp, width: "100%", minHeight: 120, marginTop: 6 }} value={edit.body} onChange={e => setEdit({ id: l.id, body: e.target.value })} />
            : <pre style={{ whiteSpace: "pre-wrap", fontFamily: "inherit", margin: "6px 0", color: "var(--hf-text-secondary)" }}>{l.body}</pre>}
          {manage && canEditLetter(l.status) && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
              {edit?.id === l.id ? <button style={btn} onClick={() => save.mutate(edit)}>Save draft</button> : <button style={btn} onClick={() => setEdit({ id: l.id, body: l.body })}>Edit draft</button>}
              <button style={btn} onClick={() => issue.mutate(l.id)}>Issue (a second person)</button>
              <button style={btn} onClick={() => drop.mutate(l.id)}>Remove draft</button>
            </div>
          )}
          {manage && l.status === "ISSUED" && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
              <input aria-label="Signed on" type="date" style={inp} value={sign.signedOn} onChange={e => setSign({ ...sign, signedOn: e.target.value })} />
              <input aria-label="Signed by" style={inp} placeholder="Signed for the client by" value={sign.signedByName} onChange={e => setSign({ ...sign, signedByName: e.target.value })} />
              <input aria-label="Signed copy reference" style={inp} placeholder="Where the signed copy is kept" value={sign.signedReference} onChange={e => setSign({ ...sign, signedReference: e.target.value })} />
              <button style={btn} onClick={() => signed.mutate(l.id)}>Record as signed</button>
            </div>
          )}
        </div>
      ))}
      {manage && running && !open && (
        <div style={{ marginTop: 8 }}>
          <textarea aria-label="New letter text" style={{ ...inp, width: "100%", minHeight: 80 }} placeholder={list.length ? "Text of the new version" : "Text of the engagement letter"} value={text} onChange={e => setText(e.target.value)} />
          <button style={btn} disabled={!text.trim() || create.isPending} onClick={() => create.mutate()}>{list.length ? "Start a new version" : "Draft the letter"}</button>
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "6px 0 0" }}>Write the letter in your firm's own wording. Once issued the text is fixed; a change is a new version.</p>
    </div>
  )
}

export function TimeSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState({ workDate: "", hours: "", description: "", billable: true })
  const [b, setB] = useState({ budgetHours: "", budgetFee: "" })
  const q = useQuery<Summary>({ queryKey: ["ap-time", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/time`)) })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-time", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const log = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/time`, { workDate: f.workDate, hours: Number(f.hours), description: f.description, billable: f.billable }), onSuccess: () => { setF({ ...f, hours: "", description: "" }); done() }, onError: fail })
  const drop = useMutation({ mutationFn: (eid: string) => apiClient.delete(`${BASE}/${id}/time/${eid}`), onSuccess: done, onError: fail })
  const budget = useMutation({ mutationFn: () => apiClient.put(`${BASE}/${id}/budget`, { budgetHours: b.budgetHours ? Number(b.budgetHours) : null, budgetFee: b.budgetFee ? Number(b.budgetFee) : null }), onSuccess: done, onError: fail })
  const s = q.data
  const running = ["ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  return (
    <div>
      <h3 style={h3}>Time and budget</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the time. Please try again.</p>}
      {s && (<>
        <p style={{ fontSize: 13, margin: "0 0 6px" }}>{usedLabel(s.hoursLogged, s.budgetHours)}{s.budgetFee != null ? ` · fee budget ${s.budgetFee}` : ""} · {s.billableHours} billable</p>
        {s.byPerson.map(p => <div key={p.userId} style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{p.userName || "Unknown user"}: {p.hours} hours</div>)}
        {s.entries.map(e => (
          <div key={e.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "5px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
            <span>{e.workDate} · {e.userName || "Unknown user"} · {e.hours} h{e.billable ? "" : " (not billable)"}{e.description ? ` · ${e.description}` : ""}</span>
            {running && <button style={btn} onClick={() => drop.mutate(e.id)}>Remove</button>}
          </div>
        ))}
        {s.entries.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No time logged yet.</p>}
      </>)}
      {running && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Date worked" type="date" style={inp} value={f.workDate} onChange={e => setF({ ...f, workDate: e.target.value })} />
          <input aria-label="Hours" style={{ ...inp, width: 80 }} placeholder="Hours" value={f.hours} onChange={e => setF({ ...f, hours: e.target.value })} />
          <input aria-label="What was done" style={{ ...inp, minWidth: 200 }} placeholder="What was done" value={f.description} onChange={e => setF({ ...f, description: e.target.value })} />
          <label style={{ fontSize: 12 }}><input type="checkbox" checked={f.billable} onChange={e => setF({ ...f, billable: e.target.checked })} /> Billable</label>
          <button style={btn} disabled={!f.workDate || !!hoursProblem(f.hours) || log.isPending} onClick={() => log.mutate()}>Log my time</button>
        </div>
      )}
      {manage && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Budget hours" style={{ ...inp, width: 120 }} placeholder="Budget hours" value={b.budgetHours} onChange={e => setB({ ...b, budgetHours: e.target.value })} />
          <input aria-label="Budget fee" style={{ ...inp, width: 140 }} placeholder="Fee budget" value={b.budgetFee} onChange={e => setB({ ...b, budgetFee: e.target.value })} />
          <button style={btn} disabled={budget.isPending} onClick={() => budget.mutate()}>Save budget</button>
        </div>
      )}
    </div>
  )
}
