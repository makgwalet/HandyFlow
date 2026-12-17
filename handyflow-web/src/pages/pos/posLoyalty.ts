// Loyalty at the till (L7). Points only: nothing here says what a point is worth, because that has not been decided (Q17).

export interface LoyaltySettings { enabled: boolean; earnRate: number | string | null }
export interface MemberView { customerId: string; customerName: string | null; status: string; pointsBalance: number; enrolledAt: string; withdrawnAt: string | null; withdrawReason: string | null }
export interface PointsEntry { type: string; points: number; reason: string | null; at: string }
export interface LoyaltyReport {
  from: string; to: string; days: number; enabled: boolean; earnRate: number | string | null; activeMembers: number; withdrawnMembers: number; pointsOutstanding: number
  pointsEarned: number; pointsReversed: number; reversedPercent: number | null; pointsExpired: number; pointsAdjusted: number; pointsRedeemed: number
  outOfBalance: number; outOfBalanceMembers: string[]
}

/** Points per rand: blank means no earning; otherwise more than zero, at most 1000, a dot, at most four decimals. */
export function parseEarnRate(text: string): { ok: true; value: number | null } | { ok: false; problem: string } {
  const t = (text ?? "").replace(/\s/g, "")
  if (t === "") return { ok: true, value: null }
  if (!/^\d+(\.\d{1,4})?$/.test(t)) return { ok: false, problem: "The earn rate must be a number with a dot and at most four decimals, or left empty for no earning" }
  const n = Number(t)
  if (n <= 0) return { ok: false, problem: "The earn rate must be more than zero, or left empty for no earning" }
  if (n > 1000) return { ok: false, problem: "The earn rate cannot be more than 1000 points per rand" }
  return { ok: true, value: n }
}

export function memberStatusText(m: Pick<MemberView, "status" | "withdrawReason">): string {
  return m.status === "ACTIVE" ? "Active member" : m.status === "WITHDRAWN" ? `Withdrawn${m.withdrawReason ? `: ${m.withdrawReason}` : ""}` : m.status
}

export function entryText(type: string): string {
  switch (type) {
    case "EARN": return "Earned on a sale"
    case "BONUS": return "Bonus"
    case "REVERSE": return "Taken back (refund or void)"
    case "REDEEM": return "Spent"
    case "EXPIRE": return "Expired"
    case "ADJUST": return "Adjusted"
    default: return type
  }
}

/** Points shown with a sign: +120, −45. */
export function signedPoints(n: number): string { return `${n > 0 ? "+" : n < 0 ? "−" : ""}${Math.abs(n).toLocaleString("en-ZA")}` }

export function withdrawProblem(reason: string): string | null {
  if (!reason.trim()) return "Say why the member is being withdrawn"
  if (reason.trim().length > 200) return "The reason can be at most 200 characters"
  return null
}

/** The report's alarm: the cached balances must match the ledger. Null when they do. */
export function reportTrouble(r: Pick<LoyaltyReport, "outOfBalance">): string | null {
  return r.outOfBalance > 0 ? `${r.outOfBalance} member(s) have a points balance that does not match their entries. Do not rely on these figures; tell your administrator.` : null
}

export const REPORT_DAYS = [7, 30, 90, 365] as const
