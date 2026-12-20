import { describe, it, expect } from "vitest"
import { stockProblem, stockRequest, stockUrl, type StockForm } from "./scmStock"

const base: StockForm = { mode: "TRANSFER", itemId: "i", fromId: "a", toId: "b", qty: "5", reason: "Needed on site" }

describe("stockProblem", () => {
  it("accepts a good transfer", () => expect(stockProblem(base, 10, 2)).toBeNull())
  it("refuses same location, missing parts and bad quantities", () => {
    expect(stockProblem({ ...base, toId: "a" }, 10, 0)).toContain("already")
    expect(stockProblem({ ...base, itemId: "" }, 10, 0)).toContain("item")
    expect(stockProblem({ ...base, toId: "" }, 10, 0)).toContain("going to")
    expect(stockProblem({ ...base, qty: "0" }, 10, 0)).toContain("more than zero")
    expect(stockProblem({ ...base, qty: "1.0001" }, 10, 0)).toContain("three decimals")
    expect(stockProblem({ ...base, reason: " " }, 10, 0)).toContain("reason")
  })
  it("never lets a move or removal go past what is there", () => {
    expect(stockProblem({ ...base, qty: "9" }, 10, 2)).toBe("Only 8 is available to move from that location")
    expect(stockProblem({ ...base, mode: "DOWN", qty: "11" }, 10, 0)).toBe("Only 10 is on hand")
    expect(stockProblem({ ...base, mode: "WASTE", qty: "11" }, 10, 0)).toBe("Only 10 is on hand")
    expect(stockProblem({ ...base, mode: "UP", qty: "11", toId: "" }, 10, 0)).toBeNull()
  })
})

describe("stockRequest and url", () => {
  it("builds the transfer body", () => {
    expect(stockRequest(base)).toEqual({ catalogueItemId: "i", fromLocationId: "a", toLocationId: "b", kind: null, qty: 5, reason: "Needed on site" })
    expect(stockUrl("TRANSFER")).toBe("/api/v1/supply-chain/stock/transfers")
  })
  it("builds an adjustment body", () => {
    expect(stockRequest({ ...base, mode: "WASTE" })).toMatchObject({ kind: "WASTE", toLocationId: null })
    expect(stockUrl("WASTE")).toBe("/api/v1/supply-chain/stock/adjustments")
  })
})
