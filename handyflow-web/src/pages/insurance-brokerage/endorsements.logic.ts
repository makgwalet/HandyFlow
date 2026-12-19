// Wording and checks for endorsements (mid-term changes to a policy). The server decides; this saves a round trip.
// An endorsement here is a record only: it changes nothing on the policy, raises no invoice and posts nothing.

export const TYPES = [["ADD_ASSET", "Add an asset"], ["REMOVE_ASSET", "Remove an asset"], ["CHANGE_COVER", "Change the cover"], ["CHANGE_DETAILS", "Change details"], ["OTHER", "Other"]] as const
export const STATUSES = [["REQUESTED", "Requested"], ["SUBMITTED", "Sent to insurer"], ["CONFIRMED", "Confirmed"], ["DECLINED", "Declined"]] as const
export const STATUS_TONE: Record<string, "neutral" | "info" | "success" | "danger"> = { REQUESTED: "neutral", SUBMITTED: "info", CONFIRMED: "success", DECLINED: "danger" }

export function labelOf(list: readonly (readonly [string, string])[], code: string): string {
  return list.find(([c]) => c === code)?.[1] ?? code
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface EndorsementForm { policyId: string; endorsementType: string; effectiveDate: string; description: string; premiumChange: string }

/** The same checks the server makes. */
export function endorsementProblem(f: EndorsementForm, needPolicy: boolean): string | null {
  if (needPolicy && !f.policyId) return "Choose the policy"
  if (!TYPES.some(([c]) => c === f.endorsementType)) return "Choose what kind of change this is"
  if (!f.effectiveDate) return "Enter the date the change takes effect"
  const d = f.description.trim()
  if (d.length < 3) return "Describe the change in a few words"
  if (d.length > 1000) return "The description is too long"
  if (looksLikeIdNumber(d)) return "Do not put identity numbers in a description"
  if (f.premiumChange.trim()) {
    const n = Number(f.premiumChange)
    if (!Number.isFinite(n) || Math.abs(n) > 1_000_000_000) return "Enter a premium change as a number"
  }
  return null
}

export function endorsementRequest(f: EndorsementForm) {
  return {
    policyId: f.policyId, endorsementType: f.endorsementType, effectiveDate: f.effectiveDate, description: f.description.trim(),
    premiumChange: f.premiumChange.trim() ? Number(f.premiumChange) : null,
  }
}

/** What staff can do next with an endorsement. Nothing once it is confirmed or declined. */
export function nextMoves(status: string): { to: string; label: string; needs: "reference" | "reason" | null }[] {
  if (status === "REQUESTED") return [{ to: "SUBMITTED", label: "Sent to insurer", needs: null }, { to: "DECLINED", label: "Decline", needs: "reason" }]
  if (status === "SUBMITTED") return [{ to: "CONFIRMED", label: "Confirmed", needs: "reference" }, { to: "DECLINED", label: "Decline", needs: "reason" }]
  return []
}

/** The text typed for a move, or the problem with it. */
export function moveProblem(needs: "reference" | "reason" | null, text: string): string | null {
  const t = text.trim()
  if (needs === "reference" && (t.length < 3 || t.length > 60)) return "Enter the insurer's reference for this change"
  if (needs === "reason") {
    if (t.length < 3) return "Say why in a few words"
    if (t.length > 500) return "The reason is too long"
    if (looksLikeIdNumber(t)) return "Do not put identity numbers in a reason"
  }
  return null
}

export function moveRequest(to: string, needs: "reference" | "reason" | null, text: string) {
  return { status: to, insurerReference: needs === "reference" ? text.trim() : null, reason: needs === "reason" ? text.trim() : null }
}

/** The signed premium note, such as "+R 120.00" or "−R 50.00"; empty when none was given. */
export function premiumNote(n: number | null): string {
  if (n == null) return ""
  const body = `R ${Math.abs(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
  return n < 0 ? `−${body}` : n > 0 ? `+${body}` : body
}
