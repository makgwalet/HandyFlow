import { describe, expect, it } from "vitest"
import { decisionText, openRequests, requestable, requestProblem, statusLabel, type DisposalDecision } from "./disposal.logic"
import type { RetentionRow } from "./retention.logic"

const row = (engagementId: string, state: string, retainUntil: string | null = "2020-01-01"): RetentionRow => ({ engagementId, name: engagementId, status: "CLOSED", endDate: null, issuedOn: null, retainUntil, state, holdReason: null })
const dec = (engagementId: string, status: string, extra: Partial<DisposalDecision> = {}): DisposalDecision => ({ id: engagementId + status, engagementId, engagementName: engagementId, status, reason: "r", requestedBy: "A", requestedAt: "", decidedBy: null, decidedAt: null, decisionNote: null, heldNow: false, ...extra })

describe("disposal decisions", () => {
  it("offers only past-retention engagements with no open request or approval", () => {
    const rows = [row("a", "PAST_RETENTION", "2021-01-01"), row("b", "PAST_RETENTION", "2019-01-01"), row("c", "WITHIN_RETENTION"), row("d", "PAST_RETENTION"), row("e", "HELD")]
    const got = requestable(rows, [dec("a", "REQUESTED"), dec("d", "REJECTED")]).map(r => r.engagementId)
    expect(got).toEqual(["b", "d"])
  })
  it("offers an engagement again after a rejection or withdrawal, not after an approval", () => {
    expect(requestable([row("a", "PAST_RETENTION")], [dec("a", "WITHDRAWN")])).toHaveLength(1)
    expect(requestable([row("a", "PAST_RETENTION")], [dec("a", "APPROVED")])).toHaveLength(0)
  })
  it("lists open requests", () => {
    expect(openRequests([dec("a", "REQUESTED"), dec("b", "APPROVED")])).toHaveLength(1)
    expect(openRequests(undefined)).toEqual([])
  })
  it("words status and a held approval plainly", () => {
    expect(statusLabel("REQUESTED")).toBe("Waiting for a decision")
    expect(decisionText(dec("a", "APPROVED", { decidedBy: "Sam", heldNow: true }))).toBe("a: Approved by Sam (a legal hold now applies)")
    expect(decisionText(dec("a", "REQUESTED"))).toBe("a: Waiting for a decision")
  })
  it("needs a reason of 10 to 500 characters", () => {
    expect(requestProblem("short")).not.toBeNull()
    expect(requestProblem("Retention period has ended")).toBeNull()
  })
})
