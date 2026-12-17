import { describe, it, expect } from "vitest"
import { countStatusText, draftsFrom, entriesFrom, lineStatusText, needsReasonOnScreen, qtyProblem, signed, uncounted, whyText, type CountLine } from "./scmCounts"

const line = (over: Partial<CountLine> = {}): CountLine => ({
  id: "l1", countId: "c0", inventoryId: "i1", catalogueItemId: "c1", expectedQty: 10, countedQty: null, varianceQty: null, unitCost: 100, varianceAmount: null,
  reasonCode: null, status: "COUNTED", reviewReasons: null, reviewedByName: null, reviewedAt: null, reviewNote: null, applied: false, ...over,
})

describe("count helpers", () => {
  it("names statuses in plain words and leaves a hidden status empty", () => {
    expect(countStatusText("SUBMITTED")).toBe("Waiting for a manager")
    expect(lineStatusText("REJECTED_INVESTIGATE")).toBe("Rejected: investigate")
    expect(lineStatusText(null)).toBe("")
  })

  it("turns review reasons into words", () => {
    expect(whyText("HIGH_VALUE,CONTROLLED_ITEM")).toBe("high value, controlled item")
    expect(whyText("")).toBe("")
    expect(whyText(null)).toBe("")
  })

  it("signs a variance", () => {
    expect(signed(2)).toBe("+2"); expect(signed(-3)).toBe("-3"); expect(signed(0)).toBe("0"); expect(signed(null)).toBe("")
  })

  it("accepts an empty quantity and refuses text and negatives", () => {
    expect(qtyProblem("")).toBeNull(); expect(qtyProblem("8")).toBeNull(); expect(qtyProblem("0")).toBeNull()
    expect(qtyProblem("abc")).toBe("Enter a number"); expect(qtyProblem("-1")).toBe("A count cannot be negative")
  })

  it("sends only lines that were typed, and stops at the first bad quantity", () => {
    expect(entriesFrom({ a: { counted: "8", reason: "MISCOUNT" }, b: { counted: "", reason: "" } }).entries)
      .toEqual([{ lineId: "a", countedQty: 8, reasonCode: "MISCOUNT" }])
    expect(entriesFrom({ a: { counted: "8", reason: "" } }).entries[0].reasonCode).toBeNull()
    expect(entriesFrom({ a: { counted: "x", reason: "" } }).problem).toBe("Enter a number")
  })

  it("starts from what the server holds and counts what is still missing", () => {
    const ls = [line({ id: "a", countedQty: 8, reasonCode: "DAMAGED" }), line({ id: "b" })]
    const d = draftsFrom(ls)
    expect(d.a).toEqual({ counted: "8", reason: "DAMAGED" })
    expect(uncounted(ls, d)).toBe(1)
    expect(uncounted(ls, { ...d, b: { counted: "5", reason: "" } })).toBe(0)
  })

  it("asks for a reason only when the difference is visible, never on a blind count", () => {
    expect(needsReasonOnScreen(line(), "8", false)).toBe(true)
    expect(needsReasonOnScreen(line(), "10", false)).toBe(false)
    expect(needsReasonOnScreen(line(), "", false)).toBe(false)
    expect(needsReasonOnScreen(line({ expectedQty: null }), "8", true)).toBe(false)
    expect(needsReasonOnScreen(line(), "8", true)).toBe(false)
  })
})
