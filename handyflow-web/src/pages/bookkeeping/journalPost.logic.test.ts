import { describe, expect, it } from "vitest"
import { needsSelfPostReason, selfPostBody, selfPostReasonProblem } from "./journalPost.logic"

describe("posting your own journal", () => {
  it("recognises the server asking for a reason, and nothing else", () => {
    expect(needsSelfPostReason({ response: { data: { errorCode: "SELF_POST_NEEDS_REASON" } } })).toBe(true)
    expect(needsSelfPostReason({ response: { data: { errorCode: "PERIOD_CLOSED" } } })).toBe(false)
    expect(needsSelfPostReason(undefined)).toBe(false)
  })
  it("wants at least ten characters", () => {
    expect(selfPostReasonProblem("short")).not.toBeNull()
    expect(selfPostReasonProblem("         x         ")).not.toBeNull()
    expect(selfPostReasonProblem("Only person in the practice")).toBeNull()
  })
  it("sends the trimmed reason", () => { expect(selfPostBody("  Sole bookkeeper here  ")).toEqual({ reason: "Sole bookkeeper here" }) })
})
