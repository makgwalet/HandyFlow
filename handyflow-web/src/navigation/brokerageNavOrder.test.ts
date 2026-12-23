import { describe, expect, it } from "vitest"
import { INSURANCE_BROKERAGE_SECTIONS } from "./moduleSections"

describe("Insurance Brokerage sidebar order", () => {
  const ids = INSURANCE_BROKERAGE_SECTIONS.groups.flatMap(g => g.sections.map(s => s.id))
  it("puts Leads first and Clients straight after it (owner decision, 23 Dec 2026)", () => {
    expect(ids[0]).toBe("leads")
    expect(ids[1]).toBe("clients")
    expect(ids[2]).toBe("policies")
  })
  it("keeps every section once", () => expect(new Set(ids).size).toBe(ids.length))
})
