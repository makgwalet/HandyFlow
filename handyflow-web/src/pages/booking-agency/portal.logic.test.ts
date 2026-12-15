import { describe, expect, it } from "vitest"
import { portalNote, portalView, removeQuestion } from "./portal.logic"
import type { PortalAccessGrant } from "../../types/bookingAgency.types"

const g = (o: Partial<PortalAccessGrant>): PortalAccessGrant => ({ id: "g1", inviteEmail: "owner@shop.co.za", status: "PENDING", invitedAt: "2026-12-01T08:00:00Z", acceptedAt: null, revokedAt: null, ...o })
const fmt = (s: string) => s.slice(0, 10)

describe("portal people", () => {
  it("shows the four states with what can be done", () => {
    expect(portalView(g({ state: "WAITING" }))).toMatchObject({ label: "Waiting to join", canResend: true, canRemove: true })
    expect(portalView(g({ state: "EXPIRED" }))).toMatchObject({ label: "Link ran out", canResend: true, canRemove: true })
    expect(portalView(g({ status: "ACTIVE", state: "ACTIVE" }))).toMatchObject({ label: "Can sign in", canResend: false, canRemove: true })
    expect(portalView(g({ status: "REVOKED", state: "REMOVED" }))).toMatchObject({ label: "Removed", canResend: false, canRemove: false })
  })
  it("works from the stored status when the server sends no state", () => {
    expect(portalView(g({})).state).toBe("WAITING")
    expect(portalView(g({ status: "ACTIVE" })).state).toBe("ACTIVE")
    expect(portalView(g({ status: "REVOKED" })).canRemove).toBe(false)
  })
  it("trusts the server's canResend when it is sent", () => {
    expect(portalView(g({ state: "WAITING", canResend: false })).canResend).toBe(false)
  })
  it("writes a plain note for each state", () => {
    expect(portalNote(g({ state: "WAITING", inviteExpiresAt: "2026-12-08T08:00:00Z" }), fmt)).toBe("Invited 2026-12-01. The link works until 2026-12-08.")
    expect(portalNote(g({ state: "EXPIRED" }), fmt)).toContain("has run out")
    expect(portalNote(g({ state: "ACTIVE", status: "ACTIVE", acceptedAt: "2026-12-02T08:00:00Z" }), fmt)).toBe("Invited 2026-12-01, joined 2026-12-02")
    expect(portalNote(g({ state: "REMOVED", status: "REVOKED", revokedAt: "2026-12-05T08:00:00Z" }), fmt)).toBe("Invited 2026-12-01, removed 2026-12-05")
  })
  it("asks a different question for someone who joined and someone who did not", () => {
    expect(removeQuestion(g({ state: "ACTIVE", status: "ACTIVE" }))).toContain("no longer be able to see")
    expect(removeQuestion(g({ state: "WAITING" }))).toContain("link will stop working")
  })
})
