import { describe, it, expect } from "vitest"
import { statusChoices } from "./transitions.logic"

const ALL = ["OPEN", "DEMAND_SENT", "PAYMENT_PLAN_ACTIVE", "DISPUTED", "HANDED_TO_LEGAL", "SETTLED", "WRITTEN_OFF", "CLOSED"]
describe("statusChoices", () => {
  it("keeps the old list when not controlled or not yet loaded", () => {
    const old = ["DEMAND_SENT", "PAYMENT_PLAN_ACTIVE", "DISPUTED", "HANDED_TO_LEGAL", "SETTLED", "WRITTEN_OFF"]
    expect(statusChoices(ALL, "OPEN", undefined)).toEqual(old)
    expect(statusChoices(ALL, "OPEN", { controlled: false, statuses: [] })).toEqual(old)
  })
  it("offers only what the server allows when controlled, in the screen's order", () => {
    expect(statusChoices(ALL, "OPEN", { controlled: true, statuses: ["PAYMENT_PLAN_ACTIVE", "DEMAND_SENT"] })).toEqual(["DEMAND_SENT", "PAYMENT_PLAN_ACTIVE"])
    expect(statusChoices(ALL, "DISPUTED", { controlled: true, statuses: [] })).toEqual([])
  })
})
