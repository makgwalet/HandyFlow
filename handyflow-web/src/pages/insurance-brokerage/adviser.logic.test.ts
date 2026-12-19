import { describe, expect, it } from "vitest"
import { adviserLabel, adviserScopeNote } from "./adviser.logic"

const people = [{ id: "u1", name: "Thandi M" }]

describe("adviser wording", () => {
  it("names the adviser, or says there is none", () => {
    expect(adviserLabel("u1", people)).toBe("Thandi M")
    expect(adviserLabel(null, people)).toBe("No adviser")
    expect(adviserLabel(undefined, people)).toBe("No adviser")
  })
  it("does not show a user id when the name is unknown", () => expect(adviserLabel("u9", people)).toBe("Another user"))
  it("explains the switch being off", () => expect(adviserScopeNote(false, 5)).toBe("Everyone with access to this module sees every client."))
  it("warns about clients with no adviser when on", () => {
    expect(adviserScopeNote(true, 0)).not.toContain("no adviser")
    expect(adviserScopeNote(true, 1)).toContain("1 client has no adviser yet, so only admins can see it")
    expect(adviserScopeNote(true, 3)).toContain("3 clients have no adviser yet, so only admins can see them")
  })
})
