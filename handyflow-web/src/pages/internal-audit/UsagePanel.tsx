// Usage meters in Audit Settings, with optional soft limits. A limit only changes how a meter is shown; nothing is blocked.

import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Meter as Bar, Panel } from "./auditUi"
import { type UsageView, limitInputProblem, meterNeedsAttention, meterPct, meterStatusLabel } from "./setup.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const btn: React.CSSProperties = { padding: "3px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-muted)" }
const field: React.CSSProperties = { width: 90, padding: "3px 6px", fontSize: 12, borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text)" }

export function UsagePanel() {
  const qc = useQueryClient()
  const canEdit = usePermissions(["AUDIT_ADMIN", "AUDIT_SETTINGS_MANAGE"])
  const [error, setError] = useState("")
  const [text, setText] = useState<Record<string, string>>({})
  const q = useQuery<UsageView>({ queryKey: ["ia-usage"], queryFn: async () => unwrap<UsageView>(await apiClient.get("/api/v1/internal-audit/usage")) })
  const save = useMutation({
    mutationFn: (p: { key: string; limit: number | null }) => apiClient.put(`/api/v1/internal-audit/usage/limits/${p.key}`, { softLimit: p.limit }).then(r => unwrap<UsageView>(r)),
    onSuccess: (v, p) => { qc.setQueryData(["ia-usage"], v); setError(""); setText(t => { const n = { ...t }; delete n[p.key]; return n }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save the limit"),
  })
  if (q.isLoading) return null
  if (q.isError || !q.data) return <p role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>Usage could not be loaded.</p>
  return (
    <Panel title="Usage">
      <div style={{ display: "grid", gap: 10, fontSize: 13 }}>
        {error && <p role="alert" style={{ margin: 0, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</p>}
        {q.data.meters.map(m => {
          const edited = text[m.key]
          const problem = edited !== undefined ? limitInputProblem(edited) : null
          return (
            <div key={m.key} style={{ display: "grid", gap: 4 }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 8 }}>
                <span>{m.label}: <strong>{m.used}</strong>{m.softLimit != null ? ` of ${m.softLimit}` : ""}</span>
                <span style={{ fontSize: 12, fontWeight: meterNeedsAttention(m.status) ? 700 : 400, color: meterNeedsAttention(m.status) ? "var(--hf-warning-text-strong)" : "var(--hf-text-muted)" }}>{meterStatusLabel(m.status)}</span>
              </div>
              {m.softLimit != null && <Bar pct={meterPct(m)} label={m.label} />}
              {canEdit && (
                <div style={{ display: "flex", gap: 6, alignItems: "center" }}>
                  <input aria-label={`Limit for ${m.label}`} placeholder="No limit" style={field} value={edited ?? (m.softLimit == null ? "" : String(m.softLimit))} onChange={e => setText(t => ({ ...t, [m.key]: e.target.value }))} inputMode="numeric" />
                  {edited !== undefined && <button style={btn} disabled={!!problem || save.isPending} title={problem ?? undefined} onClick={() => save.mutate({ key: m.key, limit: edited.trim() === "" ? null : Number(edited) })}>Save</button>}
                </div>
              )}
            </div>
          )
        })}
        <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{q.data.note}</span>
      </div>
    </Panel>
  )
}
