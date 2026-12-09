// A small control to tag one workpaper file or finding with a legal entity or business unit inside its engagement's scope. Hidden when there is nothing to show.

import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { choiceKey, tagChoices, tagText, type Line, type Tag, type UnitLite } from "./entityScope.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const ia = "/api/v1/internal-audit"
const btn: React.CSSProperties = { padding: "2px 8px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }

export function EntityTagControl({ kind, id, engagementId }: { kind: "workpaper" | "finding"; id: string; engagementId: string }) {
  const qc = useQueryClient()
  const canEdit = usePermissions(kind === "workpaper" ? ["AUDIT_MANAGE", "AUDIT_WORKPAPER_MANAGE"] : ["AUDIT_MANAGE", "AUDIT_FINDING_MANAGE"])
  const [editing, setEditing] = useState(false)
  const [pick, setPick] = useState("")
  const [error, setError] = useState("")

  const tagsQ = useQuery<Tag[]>({ queryKey: ["ia-entity-tags", engagementId], retry: false, queryFn: async () => unwrap(await apiClient.get(`${ia}/engagements/${engagementId}/entity-tags`)) })
  const scopeQ = useQuery<{ lines: Line[] }>({ queryKey: ["ia-entity-scope", "engagement", engagementId], retry: false, queryFn: async () => unwrap(await apiClient.get(`${ia}/engagements/${engagementId}/entities`)) })
  const unitsQ = useQuery<UnitLite[]>({ queryKey: ["business-units"], enabled: editing, retry: false, queryFn: async () => unwrap(await apiClient.get("/api/v1/organisation/business-units")) })

  const current = (tagsQ.data ?? []).find(t => t.id === id && t.kind.toLowerCase() === kind)
  const choices = tagChoices(scopeQ.data?.lines ?? [], unitsQ.data ?? [])
  const save = useMutation({
    mutationFn: () => {
      const c = choices.find(x => choiceKey(x) === pick)
      return apiClient.put(`${ia}/${kind === "workpaper" ? "workpaper-files" : "findings"}/${id}/entity`, c ? { legalEntityId: c.legalEntityId, businessUnitId: c.businessUnitId } : { legalEntityId: null, businessUnitId: null }).then(r => unwrap(r))
    },
    onSuccess: () => { setEditing(false); setError(""); qc.invalidateQueries({ queryKey: ["ia-entity-tags", engagementId] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "The tag could not be saved. Try again; if it keeps failing, contact support."),
  })

  if (tagsQ.isError || scopeQ.isError || !tagsQ.data || !scopeQ.data) return null
  if ((scopeQ.data.lines ?? []).length === 0 && !current) return null

  const start = () => { setPick(current && current.legalEntityId ? choiceKey({ legalEntityId: current.legalEntityId, businessUnitId: current.businessUnitId }) : ""); setError(""); setEditing(true) }
  return (
    <span style={{ fontSize: 12, display: "inline-flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
      <span style={{ color: "var(--hf-text-muted)" }}>Entity:</span>
      {!editing ? (
        <>
          <span>{tagText(current)}</span>
          {canEdit && <button type="button" style={btn} onClick={start}>{current ? "Change" : "Tag"}</button>}
        </>
      ) : (
        <>
          <select aria-label="Legal entity or business unit" value={pick} onChange={e => setPick(e.target.value)} style={{ fontSize: 12, padding: "2px 4px" }}>
            <option value="">Not tagged</option>
            {choices.map(c => <option key={choiceKey(c)} value={choiceKey(c)}>{c.text}</option>)}
          </select>
          <button type="button" style={btn} disabled={save.isPending} onClick={() => save.mutate()}>Save</button>
          <button type="button" style={btn} onClick={() => setEditing(false)}>Cancel</button>
        </>
      )}
      {error && <span role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</span>}
    </span>
  )
}
