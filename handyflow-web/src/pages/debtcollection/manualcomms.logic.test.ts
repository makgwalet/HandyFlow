import { describe, it, expect } from "vitest"
import { replyProblem, letterProblem, trackingHint, lettersAwaitingResult, EMPTY_REPLY, EMPTY_LETTER, type TimelineRow } from "./manualcomms.logic"

const row = (o: Partial<TimelineRow> = {}): TimelineRow => ({ kind: "COMMUNICATION", at: "2026-12-01", channel: "LETTER", direction: "OUTBOUND", summary: "Demand", status: "SENT", refId: "x", ...o })

describe("manualcomms.logic", () => {
  it("needs who it came from and what was said", () => {
    expect(replyProblem(EMPTY_REPLY)).toMatch(/number or address/)
    expect(replyProblem({ ...EMPTY_REPLY, channel: "EMAIL" })).toMatch(/email address/)
    expect(replyProblem({ ...EMPTY_REPLY, from: "0821234567" })).toMatch(/what the debtor said/)
    expect(replyProblem({ channel: "SMS", from: "0821234567", body: "STOP" })).toBeNull()
  })
  it("needs an address and a subject for a letter", () => {
    expect(letterProblem(EMPTY_LETTER)).toMatch(/address/)
    expect(letterProblem({ ...EMPTY_LETTER, postalAddress: "1 Main Rd" })).toMatch(/subject/)
    expect(letterProblem({ ...EMPTY_LETTER, postalAddress: "1 Main Rd", subject: "Final demand" })).toBeNull()
  })
  it("reminds about tracking only for tracked methods", () => {
    expect(trackingHint(EMPTY_LETTER)).toMatch(/tracking/)
    expect(trackingHint({ ...EMPTY_LETTER, trackingReference: "RR123" })).toBeNull()
    expect(trackingHint({ ...EMPTY_LETTER, dispatchMethod: "POST" })).toBeNull()
  })
  it("finds sent letters still waiting for a result", () => {
    expect(lettersAwaitingResult([row(), row({ status: "DELIVERED" }), row({ channel: "SMS" }), row({ direction: "INBOUND" }), row({ refId: null })])).toHaveLength(1)
  })
})
