// src/pages/earthmoving/CostRateCard.tsx
//
// What a day of an own machine costs the business. It is not the hire-out rate: it is what a project is charged for the machine's days on
// site, posted to the project's budget line when the deployment ends. Only people who may edit equipment see it.
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { apiMessage } from "./shared/format"
import { useEarthPerms } from "./shared/useEarthPerms"
import { inputStyle } from "./shared/Modal"

export default function CostRateCard({ assetId, ownershipType }: { assetId: string; ownershipType?: string | null }) {
  const perms = useEarthPerms()
  const qc = useQueryClient()
  const own = !ownershipType || ownershipType === "OWN"
  const [text, setText] = useState<string | null>(null)
  const [error, setError] = useState("")
  const [saved, setSaved] = useState(false)
  const { data } = useQuery<number | null>({
    queryKey: ["earth-cost-rate", assetId],
    enabled: perms.canWrite && own,
    retry: false,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/earthmoving/assets/${assetId}/cost-rate`); return (r.data?.data ?? r.data)?.costRateDay ?? null },
  })
  if (!perms.canWrite || !own) return null
  const shown = text ?? (data == null ? "" : String(data))
  const save = async () => {
    setError(""); setSaved(false)
    try {
      await apiClient.put(`/api/v1/earthmoving/assets/${assetId}/cost-rate`, { costRateDay: shown.trim() === "" ? null : Number(shown) })
      setText(null); setSaved(true)
      qc.invalidateQueries({ queryKey: ["earth-cost-rate", assetId] })
    } catch (e) { setError(apiMessage(e, "Could not save the cost per day")) }
  }
  return (
    <div style={{ padding: "10px 14px", background: "var(--hf-surface-muted)", borderRadius: 8 }} aria-label="Cost per day for projects">
      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 4 }}>Cost per day for projects</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginBottom: 6 }}>
        What a day of this machine costs you (not the hire-out rate). When it comes back from a project site, days on site × this amount is charged to the project's budget line.
      </div>
      <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
        <input type="number" min="0" step="0.01" aria-label="Cost per day" value={shown} onChange={e => { setText(e.target.value); setSaved(false) }} placeholder="e.g. 1800" style={{ ...inputStyle(), maxWidth: 160 }} />
        <button type="button" onClick={save} disabled={text === null} style={{ padding: "6px 12px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: text === null ? "default" : "pointer" }}>Save</button>
        {saved && <span style={{ fontSize: 12 }}>Saved</span>}
      </div>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, marginTop: 4 }}>{error}</div>}
    </div>
  )
}
