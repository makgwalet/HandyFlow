// The agency's tier and where usage stands against it. Hidden when no tier is assigned (then nothing is limited).
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fmtMoney } from "./overpayments.logic"
import { hasTier, STATUS_TEXT, usageText, type Entitlement } from "./entitlement.logic"

export default function EntitlementCard() {
  const q = useQuery<Entitlement | null>({ queryKey: ["ca-entitlement"], queryFn: async () => { const r = await apiClient.get("/api/v1/collections-agency/entitlements"); return r.data?.data ?? r.data ?? null } })
  const e = q.data
  if (!hasTier(e)) return null
  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: "12px 16px", marginTop: 16, maxWidth: 640 }}>
      <p style={{ fontSize: 13, fontWeight: 700, margin: "0 0 2px" }}>Your plan: {e.tierName ?? e.tier}</p>
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 8px" }}>{e.note}</p>
      {e.limits.map(l => (
        <div key={l.key} style={{ display: "flex", justifyContent: "space-between", gap: 12, fontSize: 12.5, padding: "3px 0", color: l.status === "OVER" || l.status === "AT_LIMIT" ? "var(--hf-danger-text)" : l.status === "NEAR" ? "var(--hf-warning-text)" : undefined }}>
          <span>{l.label}</span>
          <span><strong>{usageText(l)}</strong> · {STATUS_TEXT[l.status] ?? l.status}{l.extraCharge > 0 ? ` · extras would be ${fmtMoney(l.extraCharge)} a month excl. VAT` : ""}</span>
        </div>
      ))}
      {e.price && e.price.monthlyExclVat != null && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>Plan price {fmtMoney(e.price.monthlyExclVat)} a month excl. VAT{e.price.approved ? "" : " (not yet approved)"}</p>}
    </div>
  )
}
