// Methodology versions in Audit Settings: draft, edit requirements, publish. A published version is frozen; a new version is made by copying.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { type VersionRow, type VersionView, STAGES, byStage, canEditVersion, canPublish, itemProblem, stageLabel, versionProblem, versionStatusLabel } from "./methodology.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const base = "/api/v1/internal-audit/methodology"
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { padding: "4px 8px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }
const blank = { reference: "", title: "", requirement: "", standardReference: "", stage: "PLANNING" as string }

export function MethodologyPanel() {
  const qc = useQueryClient()
  const canEdit = usePermissions(["AUDIT_ADMIN", "AUDIT_SETTINGS_MANAGE"])
  const canPub = usePermissions(["AUDIT_ADMIN", "AUDIT_HEAD_APPROVE"])
  const [error, setError] = useState("")
  const [openId, setOpenId] = useState<string | null>(null)
  const [nv, setNv] = useState({ label: "", title: "", copyFrom: "" })
  const [item, setItem] = useState(blank)
  const list = useQuery<VersionRow[]>({ queryKey: ["ia-methodology-versions"], queryFn: async () => unwrap<VersionRow[]>(await apiClient.get(base)) })
  const detail = useQuery<VersionView>({ queryKey: ["ia-methodology", openId], queryFn: async () => unwrap<VersionView>(await apiClient.get(`${base}/${openId}`)), enabled: !!openId })
  const refresh = (v: VersionView) => { qc.setQueryData(["ia-methodology", v.version.id], v); qc.invalidateQueries({ queryKey: ["ia-methodology-versions"] }); setError("") }
  const fail = (e: any) => setError(errorOf(e, "Could not save"))
  const create = useMutation({ mutationFn: () => apiClient.post(base, { label: nv.label.trim(), title: nv.title.trim(), copyFromVersionId: nv.copyFrom || null }).then(r => unwrap<VersionView>(r)), onSuccess: v => { refresh(v); setOpenId(v.version.id); setNv({ label: "", title: "", copyFrom: "" }) }, onError: fail })
  const add = useMutation({ mutationFn: () => apiClient.post(`${base}/${openId}/items`, { ...item, reference: item.reference.trim(), title: item.title.trim() }).then(r => unwrap<VersionView>(r)), onSuccess: v => { refresh(v); setItem(blank) }, onError: fail })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${openId}/items/${id}`).then(r => unwrap<VersionView>(r)), onSuccess: refresh, onError: fail })
  const publish = useMutation({ mutationFn: (id: string) => apiClient.post(`${base}/${id}/publish`).then(r => unwrap<VersionView>(r)), onSuccess: refresh, onError: fail })
  const del = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${id}`), onSuccess: () => { setOpenId(null); qc.invalidateQueries({ queryKey: ["ia-methodology-versions"] }); setError("") }, onError: fail })

  if (list.isLoading) return null
  if (list.isError || !list.data) return <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>The methodology could not be loaded.</p>
  const nvProblem = versionProblem(nv.label, nv.title), itemErr = itemProblem(item.reference, item.title)
  const d = detail.data

  return (
    <Panel title="Methodology and standards mapping">
      <div style={{ display: "grid", gap: 10, fontSize: 13 }}>
        <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Your own audit manual, in versions. Add your own reference to a standard against any requirement; this is your mapping, and the software does not check or certify conformity. Publishing freezes a version and retires the previous one. Engagements keep the version they follow.</span>
        {error && <p role="alert" style={{ margin: 0, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
        {list.data.length === 0 && <span>No version yet.</span>}
        {list.data.map(v => (
          <div key={v.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, alignItems: "center" }}>
            <span><strong>{v.label}</strong> {v.title} <span style={{ color: "var(--hf-text-faint)" }}>({versionStatusLabel(v.status)}, {v.requirements} requirement{v.requirements === 1 ? "" : "s"})</span></span>
            <button style={btn} onClick={() => setOpenId(openId === v.id ? null : v.id)} aria-expanded={openId === v.id}>{openId === v.id ? "Close" : "Open"}</button>
          </div>
        ))}
        {openId && d && (
          <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, display: "grid", gap: 8 }}>
            {byStage(d.items).map(g => (
              <div key={g.stage}>
                <div style={{ fontSize: 11, fontWeight: 700, textTransform: "uppercase", color: "var(--hf-text-faint)" }}>{stageLabel(g.stage)}</div>
                {g.items.map(i => (
                  <div key={i.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, fontSize: 12, padding: "2px 0" }}>
                    <span><strong>{i.reference}</strong> {i.title}{i.standardReference ? <span style={{ color: "var(--hf-text-faint)" }}> ({i.standardReference})</span> : null}{i.requirement ? <span style={{ color: "var(--hf-text-faint)" }}>: {i.requirement}</span> : null}</span>
                    {canEdit && canEditVersion(d.version) && <button style={btn} aria-label={`Remove ${i.reference}`} onClick={() => remove.mutate(i.id)}>Remove</button>}
                  </div>
                ))}
              </div>
            ))}
            {d.items.length === 0 && <span style={{ fontSize: 12 }}>No requirements yet.</span>}
            {canEdit && canEditVersion(d.version) && (
              <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
                <input aria-label="Reference" placeholder="Ref (3.1)" style={{ ...field, width: 80 }} value={item.reference} onChange={e => setItem({ ...item, reference: e.target.value })} />
                <input aria-label="Requirement title" placeholder="Title" style={{ ...field, flex: 1, minWidth: 160 }} value={item.title} onChange={e => setItem({ ...item, title: e.target.value })} />
                <input aria-label="Requirement text" placeholder="What is required (optional)" style={{ ...field, flex: 2, minWidth: 180 }} value={item.requirement} onChange={e => setItem({ ...item, requirement: e.target.value })} />
                <input aria-label="Your standard reference" placeholder="Your standard ref (optional)" style={{ ...field, width: 160 }} value={item.standardReference} onChange={e => setItem({ ...item, standardReference: e.target.value })} />
                <select aria-label="Stage" style={field} value={item.stage} onChange={e => setItem({ ...item, stage: e.target.value })}>{STAGES.map(s => <option key={s} value={s}>{stageLabel(s)}</option>)}</select>
                <button style={btn} disabled={!!itemErr || add.isPending} title={itemErr ?? undefined} onClick={() => add.mutate()}>Add requirement</button>
              </div>
            )}
            <div style={{ display: "flex", gap: 6 }}>
              {canPub && canPublish(d.version) && <button style={btn} disabled={publish.isPending} onClick={() => { if (window.confirm(`Publish ${d.version.label}? It cannot be edited afterwards and the current published version is retired.`)) publish.mutate(d.version.id) }}>Publish {d.version.label}</button>}
              {canEdit && canEditVersion(d.version) && <button style={btn} disabled={del.isPending} onClick={() => { if (window.confirm(`Delete draft ${d.version.label}?`)) del.mutate(d.version.id) }}>Delete draft</button>}
            </div>
          </div>
        )}
        {canEdit && (
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <input aria-label="New version label" placeholder="Label (v2.0)" style={{ ...field, width: 110 }} value={nv.label} onChange={e => setNv({ ...nv, label: e.target.value })} />
            <input aria-label="New version title" placeholder="Title" style={{ ...field, flex: 1, minWidth: 180 }} value={nv.title} onChange={e => setNv({ ...nv, title: e.target.value })} />
            <select aria-label="Copy requirements from" style={field} value={nv.copyFrom} onChange={e => setNv({ ...nv, copyFrom: e.target.value })}>
              <option value="">Start empty</option>
              {list.data.map(v => <option key={v.id} value={v.id}>Copy from {v.label}</option>)}
            </select>
            <button style={btn} disabled={!!nvProblem || create.isPending} title={nvProblem ?? undefined} onClick={() => create.mutate()}>New draft version</button>
          </div>
        )}
      </div>
    </Panel>
  )
}
