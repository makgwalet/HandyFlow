import { describe, expect, it } from "vitest"
import { anyFilter, buildQuery, lastPage, pageSummary, rangeProblem } from "./listFilters.logic"

describe("buildQuery", () => {
  it("leaves out empty values and encodes the rest", () => {
    expect(buildQuery({ q: "acme & sons", from: "", to: undefined, page: 0, size: 25, status: null })).toBe("?q=acme%20%26%20sons&page=0&size=25")
  })
  it("is empty when nothing is given", () => { expect(buildQuery({ q: " ", from: "" })).toBe("") })
  it("keeps zero", () => { expect(buildQuery({ page: 0 })).toBe("?page=0") })
})

describe("pageSummary and lastPage", () => {
  it("describes a middle page and a short last page", () => {
    expect(pageSummary(1, 25, 130)).toBe("26–50 of 130")
    expect(pageSummary(5, 25, 130)).toBe("126–130 of 130")
  })
  it("says so when there is nothing", () => { expect(pageSummary(0, 25, 0)).toBe("No results") })
  it("finds the last page", () => {
    expect(lastPage(25, 130)).toBe(5)
    expect(lastPage(25, 125)).toBe(4)
    expect(lastPage(25, 0)).toBe(0)
  })
})

describe("rangeProblem and anyFilter", () => {
  it("refuses a range that runs backwards", () => {
    expect(rangeProblem("2026-04-01", "2026-03-31")).toMatch(/after/)
    expect(rangeProblem("2026-03-31", "2026-03-31")).toBeNull()
    expect(rangeProblem("", "2026-03-31")).toBeNull()
  })
  it("knows when a filter is active", () => {
    expect(anyFilter(["", "ALL", null, undefined, "  "])).toBe(false)
    expect(anyFilter(["", "POSTED"])).toBe(true)
  })
})
