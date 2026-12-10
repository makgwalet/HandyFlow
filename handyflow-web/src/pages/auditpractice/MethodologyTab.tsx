// The firm's methodology library: audit programmes and workpaper templates, in versions. Published versions are fixed.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { ASSERTIONS, KIND_LABEL, TEST_TYPES, VERSION_STATUS, assertionLabel, nameProblem, publishReadiness, testTypeLabel } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/methodology"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

interface Row { id: string; kind: string; name: string; description: string | null; publishedVersion: number | null; hasDraft: boolean }
interface Proc { id: string; seq: number; title: string; objective: string | null; assertion: string | null; testType: string | null }
interface Version { id: string; version: number; status: string; body: string | null; procedures: Proc[] }
interface Detail { template: Row; versions: Version[] }

export default function MethodologyTab() {
  const qc = useQueryClient()
  const manage = usePermission("AUDITPRACTICE_MANAGE") || usePermission("AUDITPRACTICE_ADMIN")
  const [open, setOpen] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [note, setNote] = useState<string | null>(null)
  const [f, setF] = useState({ kind: "PROGRAMME", name: "" })
  const list = useQuery<Row[]>({ queryKey: ["ap-methods"], queryFn: async () => unwrap(await apiClient.get(BASE)) ?? [] })
  const create = useMutation({ mutationFn: () => apiClient.post(BASE, { ...f, name: f.name.trim() }),
    onSuccess: (r: any) => { setF({ ...f, name: "" }); setError(null); qc.invalidateQueries({ queryKey: ["ap-methods"] }); setOpen(unwrap(r)?.template?.id ?? null) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.") })
  const starters = useMutation({ mutationFn: () => apiClient.post(`${BASE}/starters`, {}),
    onSuccess: (r: any) => { const d = unwrap(r); setNote(`Added ${d?.added ?? 0} starter draft(s)${d?.skipped ? `, skipped ${d.skipped} you already have` : ""}. Each needs your review before it is published.`); setError(null); qc.invalidateQueries({ queryKey: ["ap-methods"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not add the starter drafts. Please try again.") })
  if (open) return <TemplateView id={open} manage={manage} onBack={() => { setOpen(null); qc.invalidateQueries({ queryKey: ["ap-methods"] }) }} />
  const rows = list.data ?? []
  return (
    <div style={{ maxWidth: 900 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Methodology</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Your firm's own audit programmes and workpaper templates. You write them. Optional starter drafts are available below; they arrive unpublished and unreviewed. A second person publishes each version, and a published version cannot be changed.</p>
      {manage && (
        <div style={{ fontSize: 13, margin: "0 0 12px" }}>
          <button style={btn} disabled={starters.isPending} onClick={() => starters.mutate()}>Add starter drafts</button>{" "}
          <span style={{ color: "var(--hf-text-muted)" }}>Generic programmes (cash, receivables, inventory, payables, revenue, payroll, fixed assets) and workpaper outlines. Nobody qualified has reviewed them for your firm and they do not show conformity with any standard. Edit them, then have a second person publish.</span>
          {note && <div role="status" style={{ marginTop: 4 }}>{note}</div>}
        </div>
      )}
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the library. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No templates yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <span><strong>{r.name}</strong> · {KIND_LABEL[r.kind]} · {r.publishedVersion ? `version ${r.publishedVersion} published` : "not published yet"}{r.hasDraft ? " · draft in progress" : ""}</span>
          <button style={btn} onClick={() => setOpen(r.id)}>Open</button>
        </div>
      ))}
      {manage && (
        <div style={{ marginTop: 14, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <select aria-label="Template kind" style={inp} value={f.kind} onChange={e => setF({ ...f, kind: e.target.value })}>{Object.entries(KIND_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Template name" style={{ ...inp, minWidth: 240 }} placeholder="Name, e.g. Revenue" value={f.name} onChange={e => setF({ ...f, name: e.target.value })} />
          <button style={btn} disabled={!!nameProblem("template", f.name) || create.isPending} onClick={() => create.mutate()}>Add template</button>
        </div>
      )}
    </div>
  )
}

function TemplateView({ id, manage, onBack }: { id: string; manage: boolean; onBack: () => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<Detail>({ queryKey: ["ap-method", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}`)) })
  const done = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-method", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const newVersion = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/versions`, {}), onSuccess: done, onError: fail })
  const publish = useMutation({ mutationFn: (vid: string) => apiClient.post(`${BASE}/${id}/versions/${vid}/publish`, {}), onSuccess: done, onError: fail })
  const addProc = useMutation({ mutationFn: (v: { vid: string; p: any }) => apiClient.post(`${BASE}/${id}/versions/${v.vid}/procedures`, v.p), onSuccess: () => { setP({ title: "", objective: "", assertion: "", testType: "" }); done() }, onError: fail })
  const rmProc = useMutation({ mutationFn: (v: { vid: string; pid: string }) => apiClient.delete(`${BASE}/${id}/versions/${v.vid}/procedures/${v.pid}`), onSuccess: done, onError: fail })
  const saveBody = useMutation({ mutationFn: (v: { vid: string; body: string }) => apiClient.put(`${BASE}/${id}/versions/${v.vid}/body`, { body: v.body }), onSuccess: done, onError: fail })
  const rmDraft = useMutation({ mutationFn: (vid: string) => apiClient.delete(`${BASE}/${id}/versions/${vid}`), onSuccess: done, onError: fail })
  const [p, setP] = useState({ title: "", objective: "", assertion: "", testType: "" })
  const [body, setBody] = useState<string | null>(null)
  const d = q.data
  const hasDraft = !!d?.versions.some(v => v.status === "DRAFT")
  return (
    <div style={{ maxWidth: 900 }}>
      <button style={btn} onClick={onBack}>Back to the library</button>
      {q.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load this template. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {d && (<>
        <h2 style={{ fontSize: 16, fontWeight: 700, margin: "12px 0 2px" }}>{d.template.name}</h2>
        <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 10px" }}>{KIND_LABEL[d.template.kind]}</p>
        {manage && !hasDraft && <button style={btn} disabled={newVersion.isPending} onClick={() => newVersion.mutate()}>Start a new version from the latest</button>}
        {d.versions.map(v => {
          const draft = v.status === "DRAFT"
          const ready = publishReadiness(d.template.kind, v.procedures.length, v.body)
          return (
            <div key={v.id} style={{ marginTop: 14, padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
              <strong>Version {v.version}</strong> · {VERSION_STATUS[v.status]}
              {d.template.kind === "PROGRAMME" && v.procedures.map(x => (
                <div key={x.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "4px 0" }}>
                  <span>{x.seq}. {x.title}{x.assertion ? ` · ${assertionLabel(x.assertion)}` : ""}{x.testType ? ` · ${testTypeLabel(x.testType)}` : ""}{x.objective ? ` · ${x.objective}` : ""}</span>
                  {manage && draft && <button style={btn} onClick={() => rmProc.mutate({ vid: v.id, pid: x.id })}>Remove</button>}
                </div>
              ))}
              {d.template.kind === "PROGRAMME" && manage && draft && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6 }}>
                  <input aria-label="Procedure title" style={{ ...inp, minWidth: 220 }} placeholder="Procedure" value={p.title} onChange={e => setP({ ...p, title: e.target.value })} />
                  <input aria-label="Procedure objective" style={{ ...inp, minWidth: 200 }} placeholder="Objective (optional)" value={p.objective} onChange={e => setP({ ...p, objective: e.target.value })} />
                  <select aria-label="Assertion" style={inp} value={p.assertion} onChange={e => setP({ ...p, assertion: e.target.value })}><option value="">Assertion</option>{ASSERTIONS.map(a => <option key={a.value} value={a.value}>{a.label}</option>)}</select>
                  <select aria-label="Test type" style={inp} value={p.testType} onChange={e => setP({ ...p, testType: e.target.value })}><option value="">Test type</option>{TEST_TYPES.map(a => <option key={a.value} value={a.value}>{a.label}</option>)}</select>
                  <button style={btn} disabled={!p.title.trim() || addProc.isPending} onClick={() => addProc.mutate({ vid: v.id, p })}>Add procedure</button>
                </div>
              )}
              {d.template.kind === "WORKPAPER" && (draft && manage
                ? (<div>
                    <textarea aria-label="Template text" style={{ ...inp, width: "100%", minHeight: 120, marginTop: 6 }} value={body ?? v.body ?? ""} onChange={e => setBody(e.target.value)} />
                    <button style={btn} onClick={() => saveBody.mutate({ vid: v.id, body: body ?? v.body ?? "" })}>Save text</button>
                  </div>)
                : <pre style={{ whiteSpace: "pre-wrap", fontFamily: "inherit", margin: "6px 0", color: "var(--hf-text-secondary)" }}>{v.body}</pre>)}
              {manage && draft && (
                <div style={{ marginTop: 8, display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
                  <button style={btn} disabled={publish.isPending} onClick={() => publish.mutate(v.id)}>Publish (a second person)</button>
                  {v.version > 1 && <button style={btn} onClick={() => rmDraft.mutate(v.id)}>Remove draft</button>}
                  {ready && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{ready}</span>}
                </div>
              )}
            </div>
          )
        })}
      </>)}
    </div>
  )
}
