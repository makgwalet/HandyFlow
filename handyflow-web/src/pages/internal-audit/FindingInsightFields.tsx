// Root-cause category, "this repeats an earlier finding" suggestions and the severity guide, used in the Raise Finding form.

import { useEffect, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { lbl, inp } from "./auditShared"
import { type Guide, type Suggestion, canSuggest, matchText } from "./findingInsight.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const base = "/api/v1/internal-audit"

export function useFindingGuide() {
  return useQuery<Guide>({ queryKey: ["ia-finding-guide"], queryFn: async () => unwrap<Guide>(await apiClient.get(`${base}/finding-guide`)), staleTime: 3600_000 })
}

export function SeverityHint({ severity }: { severity: string }) {
  const g = useFindingGuide()
  const text = g.data?.severity?.[severity]
  return text ? <p style={{ margin: "4px 0 0", fontSize: 11, color: "var(--hf-text-faint)" }}>{text}</p> : null
}

interface Props { engagementId: string; title: string; category: string; repeatOf: string; excludeId?: string; onCategory: (c: string) => void; onRepeatOf: (id: string) => void }

export function FindingInsightFields({ engagementId, title, category, repeatOf, excludeId, onCategory, onRepeatOf }: Props) {
  const guide = useFindingGuide()
  const [typed, setTyped] = useState(title)
  useEffect(() => { const t = setTimeout(() => setTyped(title), 500); return () => clearTimeout(t) }, [title])
  const similar = useQuery<Suggestion[]>({
    queryKey: ["ia-finding-similar", engagementId, typed.trim()],
    queryFn: async () => unwrap<Suggestion[]>(await apiClient.get(`${base}/engagements/${engagementId}/findings/similar`, { params: { title: typed.trim() } })),
    enabled: canSuggest(typed),
  })
  const list = canSuggest(typed) ? (similar.data ?? []).filter(s => s.id !== excludeId) : []
  return (
    <>
      <div style={{ marginBottom: 14 }}>
        <label htmlFor="ia-eng-rc" style={lbl}>Root-cause category <span style={{ fontWeight: 400, color: "var(--hf-text-faint)" }}>(so causes can be counted across audits)</span></label>
        <select id="ia-eng-rc" value={category} onChange={e => onCategory(e.target.value)} style={inp}>
          <option value="">Not set</option>
          {Object.entries(guide.data?.categories ?? {}).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </div>
      {list.length > 0 && (
        <fieldset style={{ marginBottom: 14, border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 12px" }}>
          <legend style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text)", padding: "0 4px" }}>Could this repeat an earlier finding?</legend>
          <p style={{ margin: "0 0 6px", fontSize: 11, color: "var(--hf-text-faint)" }}>These are suggestions from similar titles. Choose one only if it is the same problem.</p>
          {list.map(s => (
            <label key={s.id} style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 12, padding: "3px 0", cursor: "pointer" }}>
              <input type="radio" name="ia-repeat" checked={repeatOf === s.id} onChange={() => onRepeatOf(s.id)} />
              <span><strong>{s.title}</strong> <span style={{ color: "var(--hf-text-faint)" }}>({s.engagementName}, {s.status.replace(/_/g, " ").toLowerCase()}, {matchText(s)})</span></span>
            </label>
          ))}
          {repeatOf && <button type="button" onClick={() => onRepeatOf("")} style={{ marginTop: 4, fontSize: 11, border: "none", background: "none", color: "var(--hf-text-muted)", cursor: "pointer", textDecoration: "underline" }}>Not a repeat</button>}
        </fieldset>
      )}
    </>
  )
}
