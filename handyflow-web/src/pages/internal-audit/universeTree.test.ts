import { describe, it, expect } from "vitest"
import { orderTree, parentChoices, reviewLabel, entityTypeLabel } from "./universeTree.logic"

const e = (id: string, name: string, parentId: string | null = null) => ({ id, name, parentId })

describe("universe tree", () => {
  it("puts children under their parent, indented, sorted by name", () => {
    const rows = orderTree([e("c", "Payroll", "f"), e("f", "Finance"), e("a", "Accounts payable", "f"), e("i", "IT")])
    expect(rows.map(r => `${"-".repeat(r.depth)}${r.entry.name}`)).toEqual(["Finance", "-Accounts payable", "-Payroll", "IT"])
  })
  it("shows an area whose parent is not in the list at the top level", () => {
    expect(orderTree([e("x", "Orphan", "gone")]).map(r => r.depth)).toEqual([0])
  })
  it("does not loop on bad data", () => {
    const rows = orderTree([e("a", "A", "b"), e("b", "B", "a"), e("s", "Self", "s")])
    expect(rows.length).toBeLessThanOrEqual(3)
  })
  it("offers neither the area itself nor its descendants as parent", () => {
    const all = [e("f", "Finance"), e("p", "Payroll", "f"), e("t", "Tax", "p"), e("i", "IT")]
    expect(parentChoices(all, "f").map(x => x.id)).toEqual(["i"])
    expect(parentChoices(all, null).length).toBe(4)
  })
  it("labels review dates", () => {
    const today = new Date(2026, 11, 3)
    expect(reviewLabel(null, today)).toBe("")
    expect(reviewLabel("2026-12-03", today)).toMatch(/^Due /)
    expect(reviewLabel("2026-01-10", today)).toMatch(/^Overdue since /)
  })
  it("names entity types", () => {
    expect(entityTypeLabel("LEGAL_ENTITY")).toBe("Legal entity")
    expect(entityTypeLabel(undefined)).toBe("Business process")
  })
})
