// Every open dispute across the agency, and the switch that holds new payment plans while a dispute is open.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { VIA_LABEL, daysOpen, type Dispute } from "./disputes.logic"

const unwrap = (r: any) => r.data?.data ?? r.data

export default function CollAgencyDisputesTab() {
  const qc = useQueryClient()
  const canAdmin = usePermission("COLLECTIONSAGENCY_ADMIN")
  const [error, setError] = useState<string | null>(null)
  const open = useQuery<Dispute[]>({ queryKey: ["ca-open-disputes"], queryFn: async () => unwrap(await apiClient.get("/api/v1/collections-agency/disputes/open")) ?? [] })
  const setting = useQuery<{ holdEnforced: boolean }>({ queryKey: ["ca-dispute-setting"], queryFn: async () => unwrap(await apiClient.get("/api/v1/collections-agency/dispute-settings")) ?? { holdEnforced: false } })
  const save = useMutation({
    mutationFn: (v: boolean) => apiClient.put("/api/v1/collections-agency/dispute-settings", { holdEnforced: v }),
    onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ca-dispute-setting"] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save the setting."),
  })
  const rows = open.data ?? []

  return (
    <div style={{ maxWidth: 760 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Disputes</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>{rows.length === 0 ? "No account is under dispute." : `${rows.length} account${rows.length === 1 ? " is" : "s are"} under dispute.`}</p>

      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 6 }}>
        <input type="checkbox" disabled={!canAdmin || setting.isLoading || save.isPending} checked={!!setting.data?.holdEnforced} onChange={e => save.mutate(e.target.checked)} />
        Do not allow a new payment plan on an account under dispute
      </label>
      {!canAdmin && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 12px" }}>Only an administrator can change this.</p>}
      {error && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}

      <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden", marginTop: 12 }}>
        {rows.map((d, i) => (
          <div key={d.id} style={{ padding: "11px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
            <strong>{d.debtorName}</strong>{d.accountReference ? ` (${d.accountReference})` : ""} · open {daysOpen(d.raisedDate)} days
            <div style={{ color: "var(--hf-text-muted)" }}>{VIA_LABEL[d.raisedVia] ?? d.raisedVia}: {d.reason}</div>
          </div>
        ))}
      </div>
    </div>
  )
}
