import { describe, it, expect } from "vitest"
import { topRecommendations, urgencyLabel, coverText, moreText } from "./posRunningLow.logic"

const r = (name: string, urgency: string) => ({ catalogueItemId: name, itemName: name, available: 1, suggestedQty: 5, urgency })

describe("topRecommendations", () => {
  it("puts the most urgent first, then by name, and caps the list", () => {
    const out = topRecommendations([r("B", "REORDER"), r("C", "STOCKOUT"), r("A", "REORDER"), r("D", "CRITICAL")], 3)
    expect(out.map((x) => x.itemName)).toEqual(["C", "D", "A"])
  })
  it("copes with nothing and with a zero cap", () => {
    expect(topRecommendations(null)).toEqual([])
    expect(topRecommendations([r("A", "REORDER")], 0)).toEqual([])
  })
  it("does not change the list it is given", () => {
    const rows = [r("B", "REORDER"), r("A", "STOCKOUT")]
    topRecommendations(rows); expect(rows[0].itemName).toBe("B")
  })
})
describe("words", () => {
  it("labels urgency, cover and the overflow", () => {
    expect(urgencyLabel("STOCKOUT")).toBe("Out of stock")
    expect(urgencyLabel("CRITICAL")).toMatch(/before a delivery/)
    expect(urgencyLabel("REORDER")).toBe("Reorder soon")
    expect(coverText(null)).toBe("no recent sales")
    expect(coverText("0.4")).toBe("less than a day")
    expect(coverText(1)).toBe("1 day")
    expect(coverText("6.6")).toBe("7 days")
    expect(moreText(12, 10)).toBe("2 more in Supply Chain")
    expect(moreText(3, 3)).toBe("")
  })
})
