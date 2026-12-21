// src/pages/complianceservices/AgreementEscalation.tsx
//
// The yearly increase for an agreement that renews itself. The fee goes up by this percentage each time the term renews.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { escalationProblem, toPercent } from "./renewalRules"

const errText = (e: unknown): string => {
  const x = e as { response?: { data?: { message?: string } }; message?: string }
  return x?.response?.data?.message ?? x?.message ?? "Something went wrong"
}

export default function AgreementEscalation({ clientId, id, percent, onSaved }: { clientId: string; id: string; percent: number; onSaved: (v: unknown) => void }) {
  const [text, setText] = useState(percent > 0 ? String(percent) : "")
  const [error, setError] = useState("")
  const problem = escalationProblem(text)
  const save = useMutation({
    mutationFn: async () => {
      const r = await apiClient.put(`/api/v1/compliance-services/clients/${clientId}/agreements/${id}/escalation`, { percent: toPercent(text) })
      return ((r.data as { data?: unknown })?.data ?? r.data)
    },
    onSuccess: v => { setError(""); onSaved(v) },
    onError: (e: unknown) => setError(errText(e)),
  })
  return (
    <div style={{ display: "grid", gap: 4 }}>
      <label htmlFor={`esc-${id}`} style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-text-muted)" }}>Yearly increase at renewal (%)</label>
      <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
        <input id={`esc-${id}`} inputMode="decimal" value={text} onChange={e => setText(e.target.value)} placeholder="0"
          style={{ width: 90, padding: "6px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }} />
        <button disabled={!!problem || save.isPending} onClick={() => save.mutate()}
          style={{ padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "transparent", color: "var(--hf-text-muted)", fontSize: 12, cursor: "pointer", opacity: problem || save.isPending ? 0.5 : 1 }}>
          Save increase
        </button>
      </div>
      {problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text, #c0392b)" }}>{problem}</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text, #c0392b)" }}>{error}</div>}
    </div>
  )
}
