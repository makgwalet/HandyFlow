import { describe, it, expect } from "vitest"
import { byText } from "./auditPractice.logic"

describe("byText", () => {
  it("names the person", () => { expect(byText("Thandi Nkosi")).toBe(" · by Thandi Nkosi"); expect(byText("  Thandi  ")).toBe(" · by Thandi") })
  it("makes a missing name visible rather than silent", () => {
    expect(byText(null)).toBe(" · by unknown user")
    expect(byText(undefined)).toBe(" · by unknown user")
    expect(byText("   ")).toBe(" · by unknown user")
  })
})
