// Programme steps linked to one methodology requirement. Used inside the engagement's Methodology tab.

import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { type StepLinkRow, type StepOption, linkableSteps, stepCountText, stepText, stepsFor } from "./methodologyStepLinks.logic"

const MUTED = "var(--hf-text-muted)"
const btn: React.CSSProperties = { padding: "2px 8px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 11, fontWeight: 600, cursor: "pointer", color: MUTED }
const field: React.CSSProperties = { padding: "3px 6px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)", maxWidth: 320 }

interface Props { engagementId: string; itemId: string; rows: StepLinkRow[] | undefined; canManage: boolean; busy: boolean; onLink: (itemId: string, stepId: string) => void; onUnlink: (itemId: string, stepId: string) => void }

export function RequirementSteps({ engagementId, itemId, rows, canManage, busy, onLink, onUnlink }: Props) {
  const [picking, setPicking] = useState(false)
  const [pick, setPick] = useState("")
  const mine = stepsFor(rows, itemId)
  // The engagement's programme steps, loaded only when someone starts linking.
  const steps = useQuery<StepOption[]>({
    queryKey: ["ia-eng-methodology-steps", engagementId], enabled: picking,
    queryFn: async () => {
      const r = await apiClient.get(`/api/v1/internal-audit/programme/engagements/${engagementId}`)
      const p = (r.data?.data ?? r.data) as { steps?: { id: string; controlCode: string; area: string; status: string }[] }
      return (p.steps ?? []).map(s => ({ id: s.id, controlCode: s.controlCode, area: s.area, status: s.status }))
    },
  })
  return (
    <div style={{ marginTop: 4, fontSize: 11 }}>
      <span style={{ color: MUTED }}>{stepCountText(mine.length)}</span>
      {mine.map(r => (
        <span key={r.stepId} style={{ marginLeft: 8 }}>
          {stepText(r)}
          {canManage && <button aria-label={`Unlink step ${r.controlCode}`} style={{ ...btn, marginLeft: 4 }} disabled={busy} onClick={() => onUnlink(itemId, r.stepId)}>Unlink</button>}
        </span>
      ))}
      {canManage && !picking && <button style={{ ...btn, marginLeft: 8 }} onClick={() => setPicking(true)}>Link a programme step</button>}
      {canManage && picking && (
        <span style={{ marginLeft: 8, display: "inline-flex", gap: 4, alignItems: "center" }}>
          {steps.isLoading && <span style={{ color: MUTED }}>Loading steps…</span>}
          {steps.isError && <span role="alert" style={{ color: "var(--hf-danger-text)" }}>The steps could not be loaded.</span>}
          {steps.data && (
            <>
              <select aria-label="Programme step to link" style={field} value={pick} onChange={e => setPick(e.target.value)}>
                <option value="">{linkableSteps(steps.data, rows, itemId).length === 0 ? "No steps to link" : "Choose a step…"}</option>
                {linkableSteps(steps.data, rows, itemId).map(s => <option key={s.id} value={s.id}>{s.controlCode} {s.area}</option>)}
              </select>
              <button style={btn} disabled={!pick || busy} onClick={() => { onLink(itemId, pick); setPick(""); setPicking(false) }}>Link</button>
            </>
          )}
          <button style={btn} onClick={() => { setPicking(false); setPick("") }}>Cancel</button>
        </span>
      )}
    </div>
  )
}
