import type { PortalAccessGrant } from "../../types/bookingAgency.types"

export type PortalView = {
  state: "WAITING" | "EXPIRED" | "ACTIVE" | "REMOVED"
  label: string
  tone: "info" | "success" | "danger" | "warning" | "neutral"
  canResend: boolean
  canRemove: boolean
}

/** What to show for one person on the portal list. Falls back to the stored status when the server sent no state. */
export function portalView(g: PortalAccessGrant): PortalView {
  const state = g.state ?? (g.status === "ACTIVE" ? "ACTIVE" : g.status === "REVOKED" ? "REMOVED" : "WAITING")
  const canResend = g.canResend ?? (state === "WAITING" || state === "EXPIRED")
  switch (state) {
    case "ACTIVE": return { state, label: "Can sign in", tone: "success", canResend: false, canRemove: true }
    case "EXPIRED": return { state, label: "Link ran out", tone: "warning", canResend, canRemove: true }
    case "REMOVED": return { state, label: "Removed", tone: "neutral", canResend: false, canRemove: false }
    default: return { state, label: "Waiting to join", tone: "info", canResend, canRemove: true }
  }
}

/** The grey line under the email. */
export function portalNote(g: PortalAccessGrant, fmt: (iso: string) => string): string {
  const v = portalView(g)
  const invited = `Invited ${fmt(g.invitedAt)}`
  if (v.state === "ACTIVE") return `${invited}, joined ${g.acceptedAt ? fmt(g.acceptedAt) : "earlier"}`
  if (v.state === "REMOVED") return `${invited}, removed ${g.revokedAt ? fmt(g.revokedAt) : ""}`.trim()
  if (v.state === "EXPIRED") return `${invited}. The link has run out, send it again.`
  return g.inviteExpiresAt ? `${invited}. The link works until ${fmt(g.inviteExpiresAt)}.` : invited
}

/** Wording for the "are you sure" question before removing someone. */
export function removeQuestion(g: PortalAccessGrant): string {
  return portalView(g).state === "ACTIVE"
    ? `Remove ${g.inviteEmail}? They will no longer be able to see this client's bookings and invoices.`
    : `Cancel the invite for ${g.inviteEmail}? Their link will stop working.`
}
