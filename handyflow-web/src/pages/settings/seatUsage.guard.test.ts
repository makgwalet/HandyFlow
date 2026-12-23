import { readFileSync } from "node:fs"
import { describe, expect, it } from "vitest"

const src = readFileSync(`${process.cwd()}/src/pages/settings/SeatUsage.tsx`, "utf8")

describe("seat usage", () => {
  it("only asks the server when the person has a billing or invite right", () => {
    expect(src).toMatch(/USAGE_RIGHTS = \['BILLING_READ', 'BILLING_MANAGE', 'USER_INVITE'\]/)
    expect(src).toMatch(/enabled: mayRead/)
    expect(src).toMatch(/usePermissions\(USAGE_RIGHTS\)/)
  })
})
