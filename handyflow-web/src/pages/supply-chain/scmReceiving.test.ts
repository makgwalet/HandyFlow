import { describe, it, expect } from "vitest"
import { rowsFor, problem, postBody, outstandingOf } from "./scmReceiving"

const lines = [
  { id: "a", itemName: "Cement", qtyOrdered: 10, qtyReceived: 4 },
  { id: "b", itemName: "Sand", qtyOrdered: 5, qtyReceived: 5 },
  { id: "c", itemName: "Brick", qtyOrdered: 2.5, qtyReceived: 0 },
]

describe("receiving", () => {
  it("lists only lines still to come, filled with what is outstanding", () => {
    const rows = rowsFor(lines)
    expect(rows.map((r) => r.poLineId)).toEqual(["a", "c"])
    expect(rows[0].receiving).toBe("6")
    expect(outstandingOf(lines[2])).toBe(2.5)
  })
  it("accepts a full delivery", () => { expect(problem(rowsFor(lines))).toBeNull() })
  it("refuses more than is outstanding", () => {
    const r = rowsFor(lines); r[0].receiving = "7"
    expect(problem(r)).toMatch(/only 6 still to come/)
  })
  it("lets rejected goods exceed nothing but needs a reason", () => {
    const r = rowsFor(lines); r[0].receiving = "6"; r[0].rejected = "2"
    expect(problem(r)).toMatch(/say why/)
    r[0].reason = "Damaged"
    expect(problem(r)).toBeNull()
  })
  it("accepts a rejected quantity above the outstanding as long as the accepted part fits", () => {
    const r = rowsFor(lines); r[0].receiving = "8"; r[0].rejected = "2"; r[0].reason = "Wet"
    expect(problem(r)).toBeNull()
  })
  it("refuses rejected above received, negatives, and an empty receipt", () => {
    const r = rowsFor(lines); r[0].receiving = "1"; r[0].rejected = "2"; r[0].reason = "x"
    expect(problem(r)).toMatch(/more than received/)
    r[0].receiving = "-1"; r[0].rejected = ""
    expect(problem(r)).toMatch(/negative/)
    const e = rowsFor(lines); e.forEach((x) => { x.receiving = "0" })
    expect(problem(e)).toMatch(/at least one line/)
  })
  it("builds the post body without empty lines", () => {
    const r = rowsFor(lines); r[1].receiving = "0"; r[0].receiving = "5"; r[0].rejected = "1"; r[0].reason = " Cracked "
    expect(postBody(r)).toEqual([{ poLineId: "a", qtyReceived: 5, qtyRejected: 1, rejectionReason: "Cracked" }])
  })
})
