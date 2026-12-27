import { describe, it, expect } from "vitest"
import { adjustMessage, canDecide, canWithdraw, type AdjustmentRequest } from "./wholesaleOps"

const req = (o: Partial<AdjustmentRequest> = {}): AdjustmentRequest => ({ id: "r1", tankId: "t1", tankName: "D1", litres: -800, reason: "Loss", status: "PENDING", requestedBy: "alice", requestedAt: "2026-11-11T10:00:00Z", ...o })

describe("wholesaleOps", () => {
  it("explains a held adjustment and says nothing for a posted one", () => {
    expect(adjustMessage({ pendingApproval: true })).toMatch(/second person/)
    expect(adjustMessage({ pendingApproval: false })).toBeNull()
    expect(adjustMessage(undefined)).toBeNull()
  })
  it("never offers the requester their own approval", () => {
    expect(canDecide(req(), "alice")).toBe(false)
    expect(canDecide(req(), "bob")).toBe(true)
    expect(canDecide(req({ status: "APPROVED" }), "bob")).toBe(false)
    expect(canWithdraw(req(), "alice")).toBe(true)
    expect(canWithdraw(req(), "bob")).toBe(false)
  })

})
