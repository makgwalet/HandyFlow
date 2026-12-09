import { describe, it, expect } from "vitest"
import { reasonText, strengthLabel, summaryText } from "./duplicates.logic"

describe("duplicates logic", () => {
  it("writes the reasons in a fixed order", () => {
    expect(reasonText(["PHONE", "EMAIL"])).toBe("Same email, same phone number")
    expect(reasonText(["NAME"])).toBe("Same name")
    expect(reasonText([])).toBe("")
  })
  it("labels weak matches so nobody acts on a name alone", () => {
    expect(strengthLabel({ strong: true })).toBe("Likely the same debtor")
    expect(strengthLabel({ strong: false })).toMatch(/check before acting/)
  })
  it("summarises", () => {
    expect(summaryText({ groups: [], totalGroups: 0, truncated: false }, 0)).toBe("No open cases look like duplicates.")
    expect(summaryText({ groups: [], totalGroups: 1, truncated: false }, 1)).toBe("1 group of cases may be the same debtor.")
    expect(summaryText({ groups: [], totalGroups: 300, truncated: true }, 200)).toMatch(/Showing the first 200/)
  })
})
