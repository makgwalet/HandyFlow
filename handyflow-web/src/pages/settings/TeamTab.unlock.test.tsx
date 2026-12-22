import { describe, expect, it } from "vitest"
import { readFileSync } from "node:fs"

// The unlock button is wired to the right endpoint and says plainly what happened. Source-level, like the other TeamTab wiring tests.
const src = readFileSync(`${process.cwd()}/src/pages/settings/TeamTab.tsx`, "utf8")

describe("TeamTab unlock sign-in", () => {
  it("posts to the unlock endpoint for the chosen user only", () => {
    expect(src).toContain("`/api/v1/identity/users/${id}/unlock-signin`")
    expect(src).toContain("unlockMutation.mutate(u.id)")
    expect(src.split("unlock-signin").length - 1).toBe(1)
  })
  it("is offered only for active users, so a deactivated person shows Reactivate and no unlock", () => {
    const at = src.indexOf("{u.status === 'ACTIVE' && (")
    expect(at).toBeGreaterThan(0)
    expect(src.slice(at, at + 200)).toContain("unlockMutation")
  })
  it("tells the administrator whether anything changed and shows a refusal", () => {
    expect(src).toContain("Sign-in unlocked. They can try again now.")
    expect(src).toContain("They were not paused. Nothing changed.")
    expect(src).toContain("Could not unlock sign-in")
    expect(src).toContain("res?.data?.data > 0")
  })
})
