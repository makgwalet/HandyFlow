// src/pages/debtcollection/CaseRulesTab.tsx
// Case rules: the switch for controlled manual status changes. Supervisor-only to change; off by default.
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { useState } from "react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { CONTROLLED_NOTE } from "./transitions.logic"

const URL = "/api/v1/debtcollection/case-controls"

export default function CaseRulesTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("DEBTCOLLECTION_ADMIN")
  const [error, setError] = useState<string | null>(null)
  const { data } = useQuery<{ controlledTransitions: boolean; requireWriteOffApproval: boolean }>({ queryKey: ["dc-case-controls"], queryFn: async () => { const r = await apiClient.get(URL); return r.data?.data ?? r.data ?? { controlledTransitions: false, requireWriteOffApproval: false } } })
  const save = useMutation({
    mutationFn: (v: { controlledTransitions: boolean; requireWriteOffApproval: boolean }) => apiClient.put(URL, v),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["dc-case-controls"] }); qc.invalidateQueries({ queryKey: ["dc-allowed"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again."),
  })
  const on = data?.controlledTransitions ?? false
  const needsApproval = data?.requireWriteOffApproval ?? false
  const send = (patch: Partial<{ controlledTransitions: boolean; requireWriteOffApproval: boolean }>) => save.mutate({ controlledTransitions: on, requireWriteOffApproval: needsApproval, ...patch })
  return (
    <div style={{ maxWidth: 700 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Case rules</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 16px" }}>Decide whether staff can move a case to any status by hand.</p>
      <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18 }}>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
          <input type="checkbox" disabled={!canAdmin || save.isPending || !data} checked={on} onChange={e => send({ controlledTransitions: e.target.checked })} />
          Control manual status changes
        </label>
        <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>{on ? CONTROLLED_NOTE : "Off: staff can move a case to any status except Closed, as before."}</p>
        {error && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: "8px 0 0" }}>{error}</p>}
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginTop: 16 }}>
          <input type="checkbox" disabled={!canAdmin || save.isPending || !data} checked={needsApproval} onChange={e => send({ requireWriteOffApproval: e.target.checked })} />
          Write-offs need a second supervisor
        </label>
        <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>{needsApproval ? "A supervisor asks for the write-off and a different supervisor approves it. If nobody else is a supervisor, the same person may approve and it is recorded as an exception." : "Off: a supervisor can write a case off directly, as before."}</p>
        {!canAdmin && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "8px 0 0" }}>Only a supervisor can change this.</p>}
      </div>
    </div>
  )
}
