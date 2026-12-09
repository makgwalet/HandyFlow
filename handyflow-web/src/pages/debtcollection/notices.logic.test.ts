import { describe, it, expect } from "vitest"
import { noticeProblem, deliveryProblem, reviewProblem, canReview } from "./notices.logic"

const ok = { noticeType: "SECTION_129", noticeVersion: "v2", addressUsed: "1 Main Rd", dispatchMethod: "POST", dispatchedDate: "2026-12-01", trackingReference: "" }

describe("notices.logic", () => {
  it("checks the notice form", () => {
    expect(noticeProblem(ok)).toBeNull()
    expect(noticeProblem({ ...ok, noticeType: "" })).toMatch(/type/)
    expect(noticeProblem({ ...ok, noticeVersion: " " })).toMatch(/version/)
    expect(noticeProblem({ ...ok, addressUsed: "" })).toMatch(/address/)
    expect(noticeProblem({ ...ok, dispatchMethod: "REGISTERED_POST" })).toMatch(/tracking/)
    expect(noticeProblem({ ...ok, dispatchMethod: "REGISTERED_POST", trackingReference: "RR123" })).toBeNull()
  })
  it("delivery needs a date when delivered", () => {
    expect(deliveryProblem("", "")).not.toBeNull()
    expect(deliveryProblem("DELIVERED", "")).toMatch(/date/)
    expect(deliveryProblem("DELIVERED", "2026-12-05")).toBeNull()
    expect(deliveryProblem("FAILED", "")).toBeNull()
  })
  it("review needs outcome and note, and delivery facts first", () => {
    expect(reviewProblem("", "x")).not.toBeNull()
    expect(reviewProblem("ACCEPTED", " ")).not.toBeNull()
    expect(reviewProblem("ACCEPTED", "Proof of delivery seen")).toBeNull()
    expect(canReview("NOT_REVIEWED", "DELIVERED")).toBe(true)
    expect(canReview("NOT_REVIEWED", "PENDING")).toBe(false)
    expect(canReview("ACCEPTED", "DELIVERED")).toBe(false)
  })
})
