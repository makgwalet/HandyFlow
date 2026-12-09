import { describe, it, expect } from "vitest"
import { sendProblem, outcomeMessage } from "./comms.logic"

const f = { channel: "SMS", purpose: "REMINDER", templateCode: "", subject: "", body: "Please pay" }

describe("comms.logic", () => {
  it("needs channel, purpose and content", () => {
    expect(sendProblem(f)).toBeNull()
    expect(sendProblem({ ...f, channel: "" })).toMatch(/how/)
    expect(sendProblem({ ...f, purpose: "" })).toMatch(/for/)
    expect(sendProblem({ ...f, body: " " })).toMatch(/template or write/)
    expect(sendProblem({ ...f, body: "", templateCode: "REM1" })).toBeNull()
  })
  it("email needs a subject for own text only", () => {
    expect(sendProblem({ ...f, channel: "EMAIL" })).toMatch(/subject/)
    expect(sendProblem({ ...f, channel: "EMAIL", subject: "Overdue" })).toBeNull()
    expect(sendProblem({ ...f, channel: "EMAIL", body: "", templateCode: "REM1" })).toBeNull()
  })
  it("explains a blocked send and its alternatives", () => {
    const o = outcomeMessage({ status: "BLOCKED", blockedReason: "Outside contact hours", suggestedAlternatives: ["EMAIL"] })
    expect(o.ok).toBe(false)
    expect(o.text).toContain("Outside contact hours")
    expect(o.text).toContain("Email")
    expect(outcomeMessage({ status: "FAILED", statusDetail: "No sender configured" }).text).toContain("No sender configured")
    expect(outcomeMessage({ status: "QUEUED" }).ok).toBe(true)
  })
})
