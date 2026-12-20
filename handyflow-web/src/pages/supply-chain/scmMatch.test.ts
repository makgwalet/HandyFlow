import { describe, it, expect } from "vitest"
import { exceptionLabel, splitExceptions, canRematch } from "./scmMatch"

describe("match problems", () => {
  it("words the common ones plainly and falls back for unknown types", () => {
    expect(exceptionLabel("MISSING_GRN")).toBe("Goods not received yet")
    expect(exceptionLabel("SOMETHING_NEW")).toBe("Something new")
  })
  it("separates open from resolved", () => {
    const r = splitExceptions([
      { id: "1", type: "MISSING_GRN", message: "m", status: "OPEN" },
      { id: "2", type: "PRICE_VARIANCE", message: "m", status: "RESOLVED", resolvedAt: "2026-12-01T00:00:00Z" },
    ])
    expect(r.open.map((x) => x.id)).toEqual(["1"])
    expect(r.resolved.map((x) => x.id)).toEqual(["2"])
  })
  it("allows a rematch only while the invoice is still open for checking", () => {
    expect(canRematch("DISPUTED")).toBe(true)
    expect(canRematch("RECEIVED")).toBe(true)
    expect(canRematch("APPROVED")).toBe(false)
    expect(canRematch("PAID")).toBe(false)
  })
})
