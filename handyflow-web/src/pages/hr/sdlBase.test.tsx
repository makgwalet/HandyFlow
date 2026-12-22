import { describe, expect, it } from "vitest"
import { SDL_BASE_HINT, sdlBaseBody } from "./sdlBase.logic"
import { readFileSync } from "node:fs"

describe("SDL base switch", () => {
  it("sends only the switch with the approval choice the server needs", () => {
    expect(sdlBaseBody(true, true)).toEqual({ allowSelfApproval: true, sdlWideBase: true })
    expect(sdlBaseBody(false, false)).toEqual({ allowSelfApproval: false, sdlWideBase: false })
  })
  it("says it is off by default, leaves UIF and PAYE alone and points to an adviser", () => {
    expect(SDL_BASE_HINT).toMatch(/UIF and PAYE do not change/)
    expect(SDL_BASE_HINT).toMatch(/payroll adviser/)
  })
  it("is shown on the Payroll checks tab and disabled without configure rights", () => {
    const src = readFileSync("src/pages/hr/PayrollChecksTab.tsx", "utf8")
    expect(src).toMatch(/aria-label="Work SDL on pay plus taxable benefits and travel"[^]*?disabled=\{!canConfigure/)
  })
})
