// Moving workpaper files into the Documents service: wording and the "what next" guide. Pure, no network.

export const STATUS_ORDER = ["PENDING", "COPYING", "COPIED", "VERIFIED", "CUTOVER", "FAILED", "VERIFICATION_FAILED", "MANUAL_REVIEW_REQUIRED", "EXCLUDED"] as const

export const STATUS_LABEL: Record<string, string> = {
  PENDING: "Waiting to copy",
  COPYING: "Copying",
  COPIED: "Copied, not yet checked",
  VERIFIED: "Checked, ready to cut over",
  CUTOVER: "Served from Documents",
  FAILED: "Copy failed",
  VERIFICATION_FAILED: "Check failed",
  MANUAL_REVIEW_REQUIRED: "Needs a person to look",
  EXCLUDED: "Left out",
}

export const labelOf = (status: string) => STATUS_LABEL[status] ?? status

export type Step = "discover" | "copy" | "verify" | "cutover" | null
export interface Next { step: Step; text: string }

/** The next sensible action, from the counts alone. Never suggests more than one thing. */
export function nextStep(by: Record<string, number>): Next {
  const n = (s: string) => by[s] ?? 0
  const total = Object.values(by).reduce((a, b) => a + b, 0)
  if (total === 0) return { step: "discover", text: "Nothing has been looked at yet. Start by looking for stored files." }
  if (n("PENDING") > 0) return { step: "copy", text: `${n("PENDING")} file(s) are waiting to be copied. Copy the next batch.` }
  if (n("COPIED") > 0) return { step: "verify", text: `${n("COPIED")} copy(ies) have not been checked yet. Check the next batch.` }
  if (n("VERIFIED") > 0) return { step: "cutover", text: `${n("VERIFIED")} file(s) are checked and ready to be served from Documents. Cut over the next batch.` }
  const stuck = n("FAILED") + n("VERIFICATION_FAILED") + n("MANUAL_REVIEW_REQUIRED") + n("COPYING")
  if (stuck > 0) return { step: null, text: `${stuck} file(s) need attention before the move can finish. See the list below.` }
  return { step: null, text: "Every file is either served from Documents or deliberately left out." }
}

export function percentText(percent: number): string { return `${Math.max(0, Math.min(100, Math.round(percent)))}% done` }

/** One line for a batch result from copy, verify, cutover, or discover. */
export function resultText(kind: "discover" | "copy" | "verify" | "cutover" | "rollback" | "release" | "recover", r: Record<string, any>): string {
  const num = (k: string) => Number(r?.[k] ?? 0)
  switch (kind) {
    case "discover": return `Looked at ${num("discovered")} file(s): ${num("pending")} ready to copy, ${num("needsReview")} need a person to look.${r?.more ? " More are waiting; run it again." : ""}`
    case "copy": return `Tried ${num("attempted")}: ${num("copied")} copied, ${num("heldForReview")} held for review, ${num("failed")} failed, ${num("blocked")} waiting on an earlier version.`
    case "verify": return `Checked ${num("checked")}: ${num("verified")} matched the source, ${num("failed")} did not.`
    case "cutover": return `${num("cutOver")} cut over, ${num("heldBack")} held back (see the list for why).`
    case "rollback": return `${num("rolledBack")} file(s) are served from the database again.`
    case "recover": return num("putBack") === 0 ? "Nothing was stuck." : `${num("putBack")} stuck copy(ies) were put back to waiting.`
    case "release": return `${num("released")} database copy(ies) released, ${num("held")} held back.`
  }
}

export const GATE_LABEL: Record<string, string> = {
  RETRIEVAL_TESTED: "Retrieval test",
  BACKUPS_VERIFIED: "Backups verified",
  OWNER_APPROVAL: "Owner approval",
}
export const GATES = ["RETRIEVAL_TESTED", "BACKUPS_VERIFIED", "OWNER_APPROVAL"] as const

/** A confirmation stops counting after this many days; mirrors the server rule. */
export const CONFIRMATION_DAYS = 14

export function gateState(at: string | undefined, now: Date = new Date()): "missing" | "current" | "stale" {
  if (!at) return "missing"
  const age = (now.getTime() - new Date(at).getTime()) / 86_400_000
  return age > CONFIRMATION_DAYS ? "stale" : "current"
}

export function noteProblem(note: string): string | null {
  return note.trim().length === 0 ? "Say what was checked or approved." : null
}

/** The request body for a cutover or rollback: the whole business, or one engagement chosen as a pilot. */
export function scopeBody(limit: number | null, engagementId: string): Record<string, unknown> {
  const body: Record<string, unknown> = {}
  if (limit != null) body.limit = limit
  if (engagementId) body.engagementId = engagementId
  return body
}

export const pilotText = (engagementName: string | null) =>
  engagementName ? `Pilot: only "${engagementName}" is affected.` : "All engagements are affected."

/** Reads a list of engagements out of either a plain array or a paged response. */
export function engagementRows(data: any): { id: string; name: string }[] {
  const d = data?.data ?? data
  const list = Array.isArray(d) ? d : Array.isArray(d?.content) ? d.content : []
  return list.filter((e: any) => e && typeof e.id === "string").map((e: any) => ({ id: e.id, name: String(e.name ?? e.title ?? e.id) }))
}
