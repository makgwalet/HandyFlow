// The Internal Audit tier and its limits: wording only. The server decides everything.

export interface TierLimit { key: string; label: string; limit: number | null; used: number; status: "NO_LIMIT" | "OK" | "NEAR" | "AT_LIMIT" | "OVER" }
export interface TierView {
  tier: string | null; tierName: string | null; enforcement: "OFF" | "MONITOR" | "ENFORCE"
  limits: TierLimit[]; price: { monthlyExclVat: number | null; approved: boolean } | null
  upgradeTo: string | null; warning: boolean; note: string
}

export const STATUS_LABEL: Record<TierLimit["status"], string> = { NO_LIMIT: "No limit", OK: "Within limit", NEAR: "Nearly at the limit", AT_LIMIT: "At the limit", OVER: "Over the limit" }
export const needsAttention = (s: TierLimit["status"]) => s === "NEAR" || s === "AT_LIMIT" || s === "OVER"

export function limitText(l: TierLimit): string {
  const unit = l.key === "STORAGE_MB" ? " MB" : ""
  return l.limit == null ? `${l.used}${unit}` : `${l.used} of ${l.limit}${unit}`
}

export function pct(l: TierLimit): number {
  if (l.limit == null || l.limit <= 0) return 0
  return Math.min(100, Math.round((l.used / l.limit) * 100))
}

const money = (n: number) => `R${n.toLocaleString("en-ZA", { maximumFractionDigits: 0 }).replace(/ /g, ",")}`

export function priceText(p: TierView["price"]): string | null {
  if (!p) return null
  if (p.monthlyExclVat == null) return "Price agreed in your contract."
  return `${money(p.monthlyExclVat)} a month, excluding VAT${p.approved ? "" : " (proposed launch price, not yet confirmed)"}`
}

/** One sentence per limit that needs attention, plainest first. */
export function warnings(v: TierView): string[] {
  const rank: Record<string, number> = { OVER: 0, AT_LIMIT: 1, NEAR: 2 }
  return v.limits.filter(l => needsAttention(l.status)).sort((a, b) => rank[a.status] - rank[b.status]).map(l => {
    const what = l.label
    if (l.status === "OVER") return `You are over the limit for ${what} (${limitText(l)}).`
    if (l.status === "AT_LIMIT") return `You are at the limit for ${what} (${limitText(l)}).`
    return `You are nearly at the limit for ${what} (${limitText(l)}).`
  })
}

export function enforcementText(v: TierView): string {
  if (!v.tier) return "No tier is assigned, so nothing is limited."
  return v.enforcement === "ENFORCE" ? "At a limit, new additions are refused. Everything you already have stays available." : v.enforcement === "MONITOR" ? "Limits are watched. Nothing is blocked." : "Limits are shown for information. Nothing is blocked."
}
