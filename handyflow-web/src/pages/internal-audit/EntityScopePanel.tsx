// Which legal entities and business units a universe item or an engagement covers. Records scope; the company switch in Settings decides whether it also limits who sees an engagement.

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Panel } from "./auditUi"
import { MODE_LABEL, has, lineText, picksFor, problem, sameSet, toPicks, toggle, type Line, type Mode, type Pick } from "./entityScope.logic"
import type { LegalEntity, BusinessUnit } from "../settings/entities.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const errorOf = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const ia = "/api/v1/internal-audit"
const btn: React.CSSProperties = { padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }

interface UniverseView { mode: Mode; lines: Line[] }
interface EngagementView { lines: Line[]; summary: string }

export function EntityScopePanel({ kind, id }: { kind: "universe" | "engagement"; id: string }) {
  const qc = useQueryClient()
  const canEdit = usePermissions(kind === "universe" ? ["AUDIT_MANAGE", "AUDIT_UNIVERSE_MANAGE"] : ["AUDIT_MANAGE", "AUDIT_ENGAGEMENT_MANAGE"])
  const path = `${ia}/${kind === "universe" ? "universe" : "engagements"}/${id}/entities`
  const key = ["ia-entity-scope", kind, id]
  const [editing, setEditing] = useState(false)
  const [mode, setMode] = useState<Mode>("ASSIGNED")
  const [picks, setPicks] = useState<Pick[]>([])
  const [error, setError] = useState("")

  const q = useQuery<UniverseView & EngagementView>({ queryKey: key, retry: false, queryFn: async () => unwrap(await apiClient.get(path)) })
  const entitiesQ = useQuery<LegalEntity[]>({ queryKey: ["legal-entities"], enabled: editing, retry: false, queryFn: async () => unwrap(await apiClient.get("/api/v1/organisation/legal-entities")) })
  const unitsQ = useQuery<BusinessUnit[]>({ queryKey: ["business-units"], enabled: editing, retry: false, queryFn: async () => unwrap(await apiClient.get("/api/v1/organisation/business-units")) })

  const save = useMutation({
    mutationFn: () => apiClient.put(path, kind === "universe" ? { mode, lines: picksFor(mode, picks) } : { lines: picks }).then(r => unwrap(r)),
    onSuccess: () => { setEditing(false); setError(""); qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["ia-entity-overview"] }) },
    onError: e => setError(errorOf(e, "The scope could not be saved. Try again; if it keeps failing, contact support.")),
  })
  const copy = useMutation({
    mutationFn: () => apiClient.post(`${path}/from-universe`, {}).then(r => unwrap(r)),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: key }) }, onError: e => setError(errorOf(e, "Nothing could be copied.")),
  })

  // Hidden when it cannot be loaded (no access, or the module is off).
  if (q.isError || !q.data) return null
  const lines = q.data.lines ?? []
  const start = () => { setMode(kind === "universe" ? (q.data!.mode === "UNASSIGNED" ? "ASSIGNED" : q.data!.mode) : "ASSIGNED"); setPicks(toPicks(lines)); setError(""); setEditing(true) }
  const prob = kind === "universe" ? problem(mode, picks) : null
  const unchanged = sameSet(picks, toPicks(lines)) && (kind === "engagement" || mode === q.data.mode)

  const heading = kind === "universe" ? "Legal entities and business units" : "Entities in scope"
  const summary = kind === "universe"
    ? (q.data.mode === "GROUP_WIDE" ? "Group-wide: belongs to no single legal entity." : q.data.mode === "UNASSIGNED" ? "Not assigned to a legal entity yet." : null)
    : (lines.length === 0 ? "No legal entity in scope yet." : null)

  return (
    <Panel title={heading} action={canEdit && !editing ? <button type="button" style={btn} onClick={start}>{lines.length || (kind === "universe" && q.data.mode === "GROUP_WIDE") ? "Change" : "Set"}</button> : undefined}>
      {error && <p role="alert" style={{ margin: "0 0 6px", fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {!editing ? (
        <div style={{ display: "grid", gap: 4, fontSize: 13 }}>
          {summary && <span style={{ color: "var(--hf-text-muted)" }}>{summary}</span>}
          {lines.length > 0 && <ul style={{ margin: 0, paddingLeft: 18 }}>{lines.map((l, i) => <li key={i}>{lineText(l)}</li>)}</ul>}
          {kind === "engagement" && lines.length === 0 && canEdit && (
            <div><button type="button" style={btn} disabled={copy.isPending} onClick={() => copy.mutate()}>Copy from the universe item</button></div>
          )}
        </div>
      ) : (
        <div style={{ display: "grid", gap: 8, fontSize: 13 }}>
          {kind === "universe" && (
            <div style={{ display: "flex", gap: 12, flexWrap: "wrap" }} role="radiogroup" aria-label="Scope of the item">
              {(["ASSIGNED", "GROUP_WIDE", "UNASSIGNED"] as Mode[]).map(m => (
                <label key={m} style={{ display: "flex", gap: 5, alignItems: "center" }}><input type="radio" name={`mode-${id}`} checked={mode === m} onChange={() => setMode(m)} />{MODE_LABEL[m]}</label>
              ))}
            </div>
          )}
          {(kind === "engagement" || mode === "ASSIGNED") && (
            entitiesQ.isLoading ? <span style={{ color: "var(--hf-text-muted)" }}>Loading…</span>
              : entitiesQ.isError || !entitiesQ.data ? <span style={{ color: "var(--hf-text-muted)" }}>The legal entities could not be loaded. They need the entity permission and are added under Settings.</span>
              : entitiesQ.data.length === 0 ? <span style={{ color: "var(--hf-text-muted)" }}>No legal entities yet. Add them under Settings first.</span>
              : (
                <div style={{ display: "grid", gap: 6 }}>
                  {entitiesQ.data.map(e => (
                    <div key={e.id}>
                      <label style={{ display: "flex", gap: 6, alignItems: "center", fontWeight: 600 }}>
                        <input type="checkbox" checked={has(picks, { legalEntityId: e.id, businessUnitId: null })} onChange={() => setPicks(toggle(picks, { legalEntityId: e.id, businessUnitId: null }))} />{e.legalName} <span style={{ fontWeight: 400, color: "var(--hf-text-faint)" }}>(whole entity)</span>
                      </label>
                      {(unitsQ.data ?? []).filter(u => u.legalEntityId === e.id && u.status === "ACTIVE").map(u => (
                        <label key={u.id} style={{ display: "flex", gap: 6, alignItems: "center", marginLeft: 22 }}>
                          <input type="checkbox" checked={has(picks, { legalEntityId: e.id, businessUnitId: u.id })} onChange={() => setPicks(toggle(picks, { legalEntityId: e.id, businessUnitId: u.id }))} />{u.name}
                        </label>
                      ))}
                    </div>
                  ))}
                </div>
              )
          )}
          {prob && <span style={{ color: "var(--hf-danger-text)" }}>{prob}</span>}
          <div style={{ display: "flex", gap: 6 }}>
            <button type="button" style={btn} disabled={save.isPending || !!prob || unchanged} onClick={() => save.mutate()}>Save</button>
            <button type="button" style={btn} onClick={() => { setEditing(false); setError("") }}>Cancel</button>
          </div>
        </div>
      )}
    </Panel>
  )
}
