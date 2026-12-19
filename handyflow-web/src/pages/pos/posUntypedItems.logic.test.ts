import { describe, it, expect } from "vitest"
import { itemLabel, kindText, summaryText } from "./posUntypedItems.logic"

describe("summaryText", () => {
  it("says nothing was sold, rather than that all is fine", () => {
    expect(summaryText({ itemsChecked: 0, itemsCapped: false, items: [] })).toBe("No catalogue items were sold in this period.")
  })
  it("says how many were checked when none is untyped", () => {
    expect(summaryText({ itemsChecked: 1, itemsCapped: false, items: [] })).toBe("1 item sold checked. None has an unset type.")
  })
  it("counts the ones to look at and warns when only the most sold were checked", () => {
    const items = [{}, {}] as never
    expect(summaryText({ itemsChecked: 500, itemsCapped: true, items })).toBe("500 items sold (the most sold; more exist) checked. 2 need a look.")
    expect(summaryText({ itemsChecked: 5, itemsCapped: false, items: [{}] as never })).toBe("5 items sold checked. 1 needs a look.")
  })
})

describe("labels", () => {
  it("names the problem and falls back when the name is unknown", () => {
    expect(kindText("NO_TYPE")).toBe("No type set")
    expect(kindText("NOT_FOUND")).toBe("No longer in the catalogue")
    expect(itemLabel({ name: "Mug", kind: "NO_TYPE" })).toBe("Mug")
    expect(itemLabel({ name: null, kind: "NOT_FOUND" })).toBe("(item not found)")
  })
})
