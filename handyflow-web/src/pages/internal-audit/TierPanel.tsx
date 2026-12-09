// The business's Internal Audit tier, its limits and where usage stands. Read only: a platform administrator assigns the tier and sets enforcement.

import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Meter as Bar, Panel } from "./auditUi"
import { STATUS_LABEL, enforcementText, limitText, needsAttention, pct, priceText, warnings, type TierView } from "./entitlement.logic"

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const warn: React.CSSProperties = { color: "var(--hf-warning-text-strong)", fontWeight: 700 }

export function useTier() {
  return useQuery<TierView>({ queryKey: ["ia-entitlements"], retry: false, queryFn: async () => unwrap<TierView>(await apiClient.get("/api/v1/internal-audit/entitlements")) })
}

export function TierPanel() {
  const q = useTier()
  if (q.isError || !q.data) return null // hidden when it cannot be loaded
  const v = q.data
  const price = priceText(v.price)
  const lines = warnings(v)
  return (
    <Panel title={v.tierName ? `Your tier: ${v.tierName}` : "Your tier"}>
      <div style={{ display: "grid", gap: 10, fontSize: 13 }}>
        {price && <span style={{ color: "var(--hf-text-muted)" }}>{price}</span>}
        <span style={{ color: "var(--hf-text-muted)" }}>{enforcementText(v)}</span>
        {lines.length > 0 && <ul role="status" style={{ margin: 0, paddingLeft: 18, ...warn }}>{lines.map((m, i) => <li key={i}>{m}</li>)}</ul>}
        {v.upgradeTo && <span>The next tier up that fits your present use is <strong>{v.upgradeTo.charAt(0) + v.upgradeTo.slice(1).toLowerCase()}</strong>. Ask your administrator to move to it.</span>}
        {v.limits.map(l => (
          <div key={l.key} style={{ display: "grid", gap: 4 }}>
            <div style={{ display: "flex", justifyContent: "space-between", gap: 8 }}>
              <span style={{ textTransform: "capitalize" }}>{l.label}: <strong>{limitText(l)}</strong></span>
              <span style={{ fontSize: 12, ...(needsAttention(l.status) ? warn : { color: "var(--hf-text-muted)" }) }}>{STATUS_LABEL[l.status]}</span>
            </div>
            {l.limit != null && <Bar pct={pct(l)} label={l.label} />}
          </div>
        ))}
        <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{v.note}</span>
      </div>
    </Panel>
  )
}

/** A short notice for the dashboard, only while a limit needs attention. */
export function TierNotice() {
  const q = useTier()
  if (q.isError || !q.data || !q.data.warning) return null
  const lines = warnings(q.data)
  if (lines.length === 0) return null
  return (
    <div role="status" style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: "10px 14px", fontSize: 13, background: "var(--hf-surface)" }}>
      <strong style={warn}>Your {q.data.tierName} tier</strong>
      <ul style={{ margin: "4px 0 0", paddingLeft: 18 }}>{lines.map((m, i) => <li key={i}>{m}</li>)}</ul>
      <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Details are in Audit Settings. Nothing you already have is ever hidden or deleted because of a limit.</span>
    </div>
  )
}
