import { describe, expect, it } from "vitest"
import { groupPoints, personHeading, pointsHeading } from "./payRunPoints.logic"

describe("pay run points grouped by person", () => {
  it("puts a point that starts with a name and number under that person and leaves the rest for the run", () => {
    const g = groupPoints([
      "2 overtime claim(s) worked in this period are still waiting for approval, so they are not in this run.",
      "Thandi Dube (E1): paid 12 of 22 working days",
      "Sipho Zulu (E2): 2 day(s) of unpaid leave deducted (400.00).",
      "Thandi Dube (E1): taxable benefits of 500.00 are included",
    ])
    expect(g.run).toEqual(["2 overtime claim(s) worked in this period are still waiting for approval, so they are not in this run."])
    expect(g.people.map(p => p.who)).toEqual(["Sipho Zulu (E2)", "Thandi Dube (E1)"])
    expect(g.people[1].points).toEqual(["paid 12 of 22 working days", "taxable benefits of 500.00 are included"])
  })
  it("never drops or rewords a point: the counts add up", () => {
    const all = ["A (1): x", "B (2): y", "A (1): z", "A run-wide note: with a colon", "Leave pay (set in the rules) is part-deducted for 3 people"]
    const g = groupPoints(all)
    expect(g.run.length + g.people.reduce((n, p) => n + p.points.length, 0)).toBe(all.length)
    expect(g.run).toEqual(["A run-wide note: with a colon", "Leave pay (set in the rules) is part-deducted for 3 people"])
  })
  it("keeps colons inside the message and handles empty and odd input", () => {
    expect(groupPoints([]).run).toEqual([]); expect(groupPoints([]).people).toEqual([])
    expect(groupPoints(["Thandi (E1): the deduction \"Loan\" (R100): not taken"]).people[0].points).toEqual(["the deduction \"Loan\" (R100): not taken"])
    expect(groupPoints(["(E1): no name"]).run).toEqual(["(E1): no name"])
    expect(groupPoints(["Thandi (E1): "]).run).toEqual(["Thandi (E1): "])
  })
  it("accepts long employee numbers and names that hold brackets", () => {
    const g = groupPoints(["Dube (Jr) (EMP-2026-000123): paid 5 days", "Mary-Ann van der Merwe-Smith (A123456789012345678901234567890123456789): ok"])
    expect(g.run).toEqual([])
    expect(g.people.map(p => p.who)).toEqual(["Dube (Jr) (EMP-2026-000123)", "Mary-Ann van der Merwe-Smith (A123456789012345678901234567890123456789)"])
  })
  it("words the headings", () => {
    expect(pointsHeading(3)).toBe("Points from the last calculation (3)")
    expect(personHeading({ who: "A (1)", points: ["x"] })).toBe("A (1): 1 point")
    expect(personHeading({ who: "A (1)", points: ["x", "y"] })).toBe("A (1): 2 points")
  })
})
