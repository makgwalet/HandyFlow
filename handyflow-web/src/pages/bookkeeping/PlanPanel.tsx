// Read-only view of the practice's plan: what is included, what is used, and what extras would cost.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { money, unwrap } from "./bookkeeping.logic"
import { extraText, priceText, usageText, type Plan } from "./plan.logic"
import { card, danger, muted } from "./ui"

export default function PlanPanel() {
  const { data } = useQuery<Plan>({ queryKey: ["bk-plan"], retry: false, queryFn: async () => unwrap(await apiClient.get("/api/v1/bookkeeping/entitlements")) as Plan })
  if (!data || !Array.isArray(data.limits)) return null
  const price = priceText(data.price, money)
  return (
    <div style={card} aria-label="Plan">
      <h3 style={{ margin: "0 0 4px" }}>Plan</h3>
      <p style={muted}>{data.tierName ?? "No plan assigned"}{price ? ` · ${price}` : ""}</p>
      {data.limits.length > 0 && (
        <ul style={{ margin: "4px 0", paddingLeft: 18, fontSize: 13 }}>
          {data.limits.map(l => <li key={l.key}>{l.label}: {usageText(l)}{extraText(l, money) ? <span style={muted}> — {extraText(l, money)}</span> : null}</li>)}
        </ul>
      )}
      {data.warning && <p role="alert" style={danger}>You are over an allowance.{data.upgradeTo ? ` The next plan, ${data.upgradeTo}, would cover your current use.` : ""}</p>}
      <p style={muted}>{data.note}</p>
    </div>
  )
}
