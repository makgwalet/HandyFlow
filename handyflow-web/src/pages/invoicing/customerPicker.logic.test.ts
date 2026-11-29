import { describe, expect, it } from "vitest"
import { moreText, pickerPath, withSelected } from "./customerPicker.logic"

describe("customer picker logic", () => {
  it("asks for a short sorted page, with the search when there is one", () => {
    expect(pickerPath("")).toBe("/api/v1/crm/customers?size=25&sort=name,asc")
    expect(pickerPath("  ")).toBe("/api/v1/crm/customers?size=25&sort=name,asc")
    expect(pickerPath(" Acme & Sons ")).toBe("/api/v1/crm/customers?size=25&sort=name,asc&search=Acme%20%26%20Sons")
  })
  it("keeps the chosen customer in the list once, at the top", () => {
    const list = [{ id: "a", name: "A" }]
    expect(withSelected(list, { id: "b", name: "B" })).toEqual([{ id: "b", name: "B" }, { id: "a", name: "A" }])
    expect(withSelected(list, { id: "a", name: "A" })).toBe(list)
    expect(withSelected(list, null)).toBe(list)
    expect(withSelected(list, { id: "", name: "" })).toBe(list)
  })
  it("says when the list is cut", () => {
    expect(moreText(25, 600)).toBe("Showing the first 25 of 600 customers. Type to narrow the list.")
    expect(moreText(25, 25)).toBeNull()
    expect(moreText(3, 3)).toBeNull()
  })
})
