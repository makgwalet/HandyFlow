import { describe, expect, it } from "vitest"
import { apiMessage, canDelete, canUndoBooking, canUnmatch } from "./bankLine.logic"

describe("which actions a statement line offers", () => {
  it("an unmatched line can be deleted and has nothing to un-match", () => {
    const t = { reconciled: false, reconcileKind: null }
    expect(canUnmatch(t)).toBe(false)
    expect(canDelete(t)).toBe(true)
  })
  it("a line matched to an existing journal line can be un-matched, and is not offered for deletion", () => {
    const t = { reconciled: true, reconcileKind: "MATCHED" }
    expect(canUnmatch(t)).toBe(true)
    expect(canDelete(t)).toBe(false)
  })
  it("a line booked by a new journal or a rule cannot be un-matched; delete is offered and the server explains", () => {
    for (const kind of ["NEW_JOURNAL", "RULE"]) {
      const t = { reconciled: true, reconcileKind: kind }
      expect(canUnmatch(t)).toBe(false)
      expect(canDelete(t)).toBe(true)
    }
  })
})

describe("undoing a booked line", () => {
  it("is offered for a line booked by a new journal or a rule, and only for those", () => {
    expect(canUndoBooking({ reconciled: true, reconcileKind: "NEW_JOURNAL" })).toBe(true)
    expect(canUndoBooking({ reconciled: true, reconcileKind: "RULE" })).toBe(true)
    expect(canUndoBooking({ reconciled: true, reconcileKind: "MATCHED" })).toBe(false)
    expect(canUndoBooking({ reconciled: false, reconcileKind: null })).toBe(false)
    expect(canUndoBooking({ reconciled: false, reconcileKind: "NEW_JOURNAL" })).toBe(false)
  })
})

describe("apiMessage", () => {
  it("uses the server's sentence", () => {
    expect(apiMessage({ response: { data: { message: "Un-match it first" } } }, "Failed")).toBe("Un-match it first")
  })
  it("falls back when there is none, or it is not text", () => {
    expect(apiMessage(new Error("x"), "Failed")).toBe("Failed")
    expect(apiMessage({ response: { data: { message: { a: 1 } } } }, "Failed")).toBe("Failed")
    expect(apiMessage({ response: { data: { message: "  " } } }, "Failed")).toBe("Failed")
    expect(apiMessage(null, "Failed")).toBe("Failed")
  })
})
