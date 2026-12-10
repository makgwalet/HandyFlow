// Group audit: the components of this engagement (the firm's own engagements or an outside auditor), the firm's written instruction to each and the response.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { COMPONENT_SCOPE, componentProblem, money } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const today = () => new Date().toISOString().slice(0, 10)

interface Row { id: string; ref: string; name: string; kind: string; linkedEngagementId: string | null; linkedReference: string | null; linkedStatus: string | null; linkedReportIssued: string | null; auditorName: string | null
  scope: string; componentMateriality: number | null; note: string | null; status: string; withdrawnReason: string | null; instructionText: string | null; instructedOn: string | null; responseReceivedOn: string | null; responseNote: string | null }
interface Overview { components: Row[]; groupOverallMateriality: number | null }
type Act = { id: string; kind: "instruct" | "response" | "withdraw"; date: string; text: string }
const empty = { name: "", kind: "INTERNAL", linked: "", auditor: "", scope: "FULL_SCOPE", materiality: "", note: "" }

export function ComponentSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState(empty)
  const [editing, setEditing] = useState<string | null>(null)
  const [a, setA] = useState<Act | null>(null)
  const q = useQuery<Overview>({ queryKey: ["ap-components", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements/${id}/components`)) })
  const eng = useQuery<{ id: string; reference: string; name: string }[]>({ queryKey: ["ap-engagements"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/engagements`)) ?? [] })
  const done = () => { setError(null); setA(null); setEditing(null); setF(empty); qc.invalidateQueries({ queryKey: ["ap-components", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const body = () => ({ name: f.name.trim(), kind: f.kind, linkedEngagementId: f.kind === "INTERNAL" ? f.linked : null, auditorName: f.kind === "EXTERNAL" ? f.auditor.trim() : null,
    scope: f.scope, componentMateriality: f.materiality.trim() ? Number(f.materiality) : null, note: f.note.trim() || null })
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/engagements/${id}/components/${editing}`, body()) : apiClient.post(`${BASE}/engagements/${id}/components`, body()), onSuccess: done, onError: fail })
  const act = useMutation({ mutationFn: () => {
    const u = `${BASE}/engagements/${id}/components/${a!.id}`
    if (a!.kind === "instruct") return apiClient.post(`${u}/instruct`, { text: a!.text.trim(), instructedOn: a!.date })
    if (a!.kind === "response") return apiClient.post(`${u}/response`, { receivedOn: a!.date, note: a!.text.trim() })
    return apiClient.post(`${u}/withdraw`, { reason: a!.text.trim() })
  }, onSuccess: done, onError: fail })
  const o = q.data
  const rows = o?.components ?? []
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const formProblem = componentProblem(f.name, f.kind, f.linked, f.auditor, f.materiality)
  const startEdit = (r: Row) => { setEditing(r.id); setF({ name: r.name, kind: r.kind, linked: r.linkedEngagementId ?? "", auditor: r.auditorName ?? "", scope: r.scope, materiality: r.componentMateriality === null ? "" : String(r.componentMateriality), note: r.note ?? "" }) }
  const others = (eng.data ?? []).filter(e => e.id !== id)
  return (
    <section>
      <h3 style={h3}>Group components</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the components. Please try again.</p>}
      {o && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No components. Add them if this engagement is a group audit.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {r.name} · {r.kind === "INTERNAL" ? `firm engagement ${r.linkedReference} (${r.linkedStatus?.toLowerCase()}${r.linkedReportIssued ? `, report issued ${r.linkedReportIssued}` : ""})` : `outside auditor ${r.auditorName}`} · {COMPONENT_SCOPE[r.scope]}
          {r.status === "WITHDRAWN" ? ` · withdrawn: ${r.withdrawnReason}` : ""}
          {r.componentMateriality !== null && <div style={{ color: "var(--hf-text-secondary)" }}>Component materiality {money(r.componentMateriality)}{o!.groupOverallMateriality !== null ? ` (${r.componentMateriality >= o!.groupOverallMateriality ? "at or above" : "below"} the group's approved overall materiality of ${money(o!.groupOverallMateriality)})` : ""}</div>}
          {r.note && <div style={{ color: "var(--hf-text-secondary)" }}>{r.note}</div>}
          {r.instructedOn ? <div style={{ whiteSpace: "pre-wrap" }}>Instruction sent {r.instructedOn}: {r.instructionText}</div> : r.status === "ACTIVE" ? <div style={{ color: "var(--hf-text-muted)" }}>Not instructed yet.</div> : null}
          {r.responseReceivedOn && <div>Response received {r.responseReceivedOn}: {r.responseNote}</div>}
          {open && r.status === "ACTIVE" && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 3 }}>
              {!r.instructedOn && <><button style={btn} onClick={() => setA({ id: r.id, kind: "instruct", date: today(), text: "" })}>Instruct {r.ref}</button><button style={btn} onClick={() => startEdit(r)}>Edit {r.ref}</button></>}
              {r.instructedOn && !r.responseReceivedOn && <button style={btn} onClick={() => setA({ id: r.id, kind: "response", date: today(), text: "" })}>Record response from {r.ref}</button>}
              <button style={btn} onClick={() => setA({ id: r.id, kind: "withdraw", date: "", text: "" })}>Withdraw {r.ref}</button>
            </div>
          )}
          {a?.id === r.id && (
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
              {a.kind !== "withdraw" && <input aria-label={a.kind === "instruct" ? "Date sent" : "Date received"} type="date" style={inp} value={a.date} onChange={e => setA({ ...a, date: e.target.value })} />}
              <input aria-label={a.kind === "instruct" ? "Instruction" : a.kind === "response" ? "What was received" : "Reason for withdrawing"} style={{ ...inp, minWidth: 360 }} placeholder={a.kind === "instruct" ? "The firm's written instruction" : a.kind === "response" ? "What was received" : "Why it is withdrawn"} value={a.text} onChange={e => setA({ ...a, text: e.target.value })} />
              <button style={btn} disabled={!a.text.trim() || (a.kind !== "withdraw" && !a.date) || act.isPending} onClick={() => act.mutate()}>Save</button>
              <button style={btn} onClick={() => setA(null)}>Cancel entry</button>
            </div>
          )}
        </div>
      ))}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Component name" style={inp} placeholder="Component name" value={f.name} onChange={e => setF({ ...f, name: e.target.value })} />
          <select aria-label="Component kind" style={inp} value={f.kind} onChange={e => setF({ ...f, kind: e.target.value })}><option value="INTERNAL">The firm's own engagement</option><option value="EXTERNAL">Outside component auditor</option></select>
          {f.kind === "INTERNAL" && <select aria-label="Firm engagement" style={inp} value={f.linked} onChange={e => setF({ ...f, linked: e.target.value })}><option value="">Choose engagement</option>{others.map(e => <option key={e.id} value={e.id}>{e.reference} {e.name}</option>)}</select>}
          {f.kind === "EXTERNAL" && <input aria-label="Component auditor" style={inp} placeholder="Component auditor" value={f.auditor} onChange={e => setF({ ...f, auditor: e.target.value })} />}
          <select aria-label="Component scope" style={inp} value={f.scope} onChange={e => setF({ ...f, scope: e.target.value })}>{Object.entries(COMPONENT_SCOPE).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Component materiality" style={{ ...inp, width: 160 }} inputMode="decimal" placeholder="Materiality (optional)" value={f.materiality} onChange={e => setF({ ...f, materiality: e.target.value })} />
          <input aria-label="Component note" style={{ ...inp, minWidth: 220 }} placeholder="Note (optional)" value={f.note} onChange={e => setF({ ...f, note: e.target.value })} />
          <button style={btn} disabled={!!formProblem || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Add component"}</button>
          {editing && <button style={btn} onClick={() => { setEditing(null); setF(empty) }}>Cancel entry</button>}
          {formProblem && f.name.trim() && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{formProblem}</span>}
        </div>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The firm writes its own instructions; none are supplied. Once sent, the instruction, scope and component are fixed, and a response is recorded once. A component is never deleted: withdraw it with a reason. Scope names are labels only. The component materiality is the firm's own figure, set beside the group's for you to judge.</p>
    </section>
  )
}
