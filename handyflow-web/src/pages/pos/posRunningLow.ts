// "Running low" card helpers. Supply Chain does the work (what to reorder, how much); POS only shows it.

export interface Recommendation {
  catalogueItemId: string
  itemName: string
  available: number | string
  daysCover?: number | string | null
  suggestedQty: number | string
  urgency: string          // STOCKOUT | CRITICAL | REORDER
  reason?: string | null
}

const RANK: Record<string, number> = { STOCKOUT: 0, CRITICAL: 1, REORDER: 2 }

/** Most urgent first (the server already sorts this way; this keeps the card right if it ever does not), then name; at most `max`. */
export function topRecommendations(rows: Recommendation[] | null | undefined, max = 10): Recommendation[] {
  return [...(rows ?? [])]
    .sort((a, b) => (RANK[a.urgency] ?? 9) - (RANK[b.urgency] ?? 9) || a.itemName.localeCompare(b.itemName))
    .slice(0, Math.max(0, max))
}

export function urgencyLabel(u: string): string {
  return u === "STOCKOUT" ? "Out of stock" : u === "CRITICAL" ? "Will run out before a delivery" : "Reorder soon"
}

export function coverText(d: number | string | null | undefined): string {
  if (d == null || d === "") return "no recent sales"
  const n = Number(d)
  if (!isFinite(n)) return "no recent sales"
  return n < 1 ? "less than a day" : `${Math.round(n)} day${Math.round(n) === 1 ? "" : "s"}`
}

export function moreText(total: number, shown: number): string {
  return total > shown ? `${total - shown} more in Supply Chain` : ""
}
