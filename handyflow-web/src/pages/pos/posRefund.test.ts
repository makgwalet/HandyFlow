import { describe, it, expect } from "vitest"
import { refundLinesBody, damagedCount } from "./posRefund"

const items = [{ id: "a", qty: 2 }, { id: "b", qty: "3" }]

describe("refundLinesBody", () => {
  it("is exactly the old shape when nothing is ticked", () => {
    expect(refundLinesBody(items, {}, {})).toEqual([
      { transactionItemId: "a", qtyReturned: 2 },
      { transactionItemId: "b", qtyReturned: 3 },
    ])
    expect(Object.keys(refundLinesBody(items, {}, {})[0])).toEqual(["transactionItemId", "qtyReturned"])
  })
  it("marks only the ticked lines as damaged and uses typed quantities", () => {
    expect(refundLinesBody(items, { a: "1" }, { b: true })).toEqual([
      { transactionItemId: "a", qtyReturned: 1 },
      { transactionItemId: "b", qtyReturned: 3, disposition: "DAMAGED" },
    ])
  })
  it("an unticked box set back to false adds nothing", () => {
    expect(refundLinesBody(items, {}, { a: false })[0]).not.toHaveProperty("disposition")
  })
  it("copes with no items", () => { expect(refundLinesBody(undefined, {}, {})).toEqual([]) })
})

describe("damagedCount", () => {
  it("counts ticked lines that return something", () => {
    expect(damagedCount(items, {}, { a: true, b: true })).toBe(2)
    expect(damagedCount(items, { a: "0" }, { a: true, b: true })).toBe(1)
    expect(damagedCount(items, {}, {})).toBe(0)
  })
})
