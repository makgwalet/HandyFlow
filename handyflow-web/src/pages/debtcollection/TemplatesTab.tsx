// Message templates: the wording staff pick when they send an SMS or email from a case. Publishing an existing code makes a new version; old versions are kept.
import { Fragment, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { BUILT_IN, EMPTY_TEMPLATE, TEMPLATE_CHANNELS, preview, templateProblem, type Template } from "./templates.logic"

const BASE = "/api/v1/debtcollection/communication-templates"
const unwrap = (r: any) => r.data?.data ?? r.data ?? []
const inp: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, fontFamily: "inherit", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", fontSize: 13, fontWeight: 600, cursor: "pointer" }
const th: React.CSSProperties = { textAlign: "left", padding: "6px 8px", fontSize: 12, color: "var(--hf-text-muted)", borderBottom: "1px solid var(--hf-border)" }
const td: React.CSSProperties = { padding: "7px 8px", fontSize: 13, borderBottom: "1px solid var(--hf-border)", verticalAlign: "top" }

export default function TemplatesTab() {
  const qc = useQueryClient()
  const canRead = usePermission("DEBTCOLLECTION_READ") || usePermission("DEBTCOLLECTION_MANAGE") || usePermission("DEBTCOLLECTION_ADMIN")
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const [form, setForm] = useState({ ...EMPTY_TEMPLATE })
  const [open, setOpen] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const list = useQuery<Template[]>({ queryKey: ["dc-tpl"], queryFn: async () => unwrap(await apiClient.get(BASE)), enabled: canRead })
  const versions = useQuery<Template[]>({ queryKey: ["dc-tpl-versions", open], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${encodeURIComponent(open!)}/versions`)), enabled: canRead && open !== null })
  const publish = useMutation({
    mutationFn: () => apiClient.post(BASE, { code: form.code.trim(), channel: form.channel, subject: form.channel === "EMAIL" ? form.subject.trim() : (form.subject.trim() || null), body: form.body }),
    onSuccess: () => { setError(null); setMessage(`Published ${form.code.trim().toUpperCase()}.`); setForm({ ...EMPTY_TEMPLATE }); qc.invalidateQueries({ queryKey: ["dc-tpl"] }); qc.invalidateQueries({ queryKey: ["dc-tpl-versions"] }) },
    onError: (e: any) => { setMessage(null); setError(e?.response?.data?.message ?? "Could not publish. Please try again.") },
  })

  if (!canRead) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>You do not have access to message templates.</p>
  const problem = templateProblem(form)
  const rows = list.data ?? []
  const edit = (t: Template) => { setForm({ code: t.code, channel: t.channel, subject: t.subject ?? "", body: t.body }); setMessage(null) }

  return (
    <div style={{ maxWidth: 960 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Message templates</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Ready-made wording for messages sent from a case. You can use {BUILT_IN.map(b => `{{${b}}}`).join(", ")} and {"{{custom.name}}"}. Publishing a code that already exists makes a new version; earlier versions are kept, and messages already sent keep the version they used. Have the wording checked by whoever is responsible for compliance before it is used.</p>
      {message && <p role="status" style={{ fontSize: 13 }}>{message}</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the templates. Please try again.</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No templates yet.</p>}
      {rows.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: 18 }}>
          <thead><tr><th style={th}>Code</th><th style={th}>Channel</th><th style={th}>Version</th><th style={th}>Text</th><th style={th} /></tr></thead>
          <tbody>{rows.map(t => (
            <Fragment key={t.id}>
              <tr>
                <td style={td}>{t.code}</td><td style={td}>{t.channel}</td><td style={td}>v{t.templateVersion}</td>
                <td style={td}>{t.subject && <div><strong>{t.subject}</strong></div>}{t.body}</td>
                <td style={td}>
                  <button style={{ ...btn, padding: "4px 10px", fontSize: 12 }} onClick={() => setOpen(open === t.code ? null : t.code)}>{open === t.code ? "Hide versions" : "Versions"}</button>{" "}
                  {canAdmin && <button style={{ ...btn, padding: "4px 10px", fontSize: 12 }} onClick={() => edit(t)}>New version</button>}
                </td>
              </tr>
              {open === t.code && (
                <tr><td style={td} colSpan={5}>
                  {versions.isLoading ? "Loading..." : (versions.data ?? []).map(v => <div key={v.id} style={{ marginBottom: 6 }}><strong>v{v.templateVersion}</strong> · {(v.createdAt ?? "").slice(0, 10)}{v.latest ? " · current" : ""}<div style={{ color: "var(--hf-text-secondary)" }}>{v.body}</div></div>)}
                </td></tr>
              )}
            </Fragment>
          ))}</tbody>
        </table>
      )}
      {canAdmin ? (
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12 }}>
          <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 8 }}>Publish a template</div>
          <div style={{ display: "flex", gap: 8, marginBottom: 8, flexWrap: "wrap" }}>
            <input aria-label="Template code" placeholder="CODE" value={form.code} onChange={e => setForm(f => ({ ...f, code: e.target.value }))} style={{ ...inp, width: 200 }} />
            <select aria-label="Template channel" value={form.channel} onChange={e => setForm(f => ({ ...f, channel: e.target.value }))} style={inp}>{TEMPLATE_CHANNELS.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}</select>
            {form.channel === "EMAIL" && <input aria-label="Template subject" placeholder="Subject" value={form.subject} onChange={e => setForm(f => ({ ...f, subject: e.target.value }))} style={{ ...inp, flex: 1, minWidth: 200 }} />}
          </div>
          <textarea aria-label="Template text" rows={4} placeholder="Message text" value={form.body} onChange={e => setForm(f => ({ ...f, body: e.target.value }))} style={{ ...inp, width: "100%", resize: "vertical", marginBottom: 8 }} />
          {form.body.trim() && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>Example: {preview(form.body)}</p>}
          {problem && (form.code || form.body) && <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>{problem}</p>}
          <button style={btn} disabled={!!problem || publish.isPending} onClick={() => publish.mutate()}>Publish</button>
        </div>
      ) : <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>Only supervisors with administrator access can publish templates.</p>}
    </div>
  )
}
