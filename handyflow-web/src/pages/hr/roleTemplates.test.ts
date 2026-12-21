import { describe, it, expect } from "vitest"
import { addedMessage, canAddRoleTemplate, permissionList } from "./roleTemplates.logic"

describe("starting roles", () => {
  it("lets only a role admin add one", () => {
    expect(canAddRoleTemplate(["ROLE_MANAGE"])).toBe(true)
    expect(canAddRoleTemplate(["HR_MANAGE"])).toBe(false)
    expect(canAddRoleTemplate([])).toBe(false)
  })
  it("says nobody has the role yet", () => {
    expect(addedMessage({ roleId: "r", name: "HR officer", permissions: ["HR_READ", "HR_MANAGE"], missing: [] }))
      .toBe('"HR officer" was added with 2 permissions. Nobody has it yet: give it to people on the Roles screen.')
    expect(addedMessage({ roleId: "r", name: "X", permissions: ["A"], missing: [] })).toContain("1 permission.")
  })
  it("names permissions that were left out", () => {
    expect(addedMessage({ roleId: "r", name: "X", permissions: ["A"], missing: ["B", "C"] })).toContain("were left out: B, C.")
    expect(addedMessage({ roleId: "r", name: "X", permissions: ["A"], missing: undefined as never })).not.toContain("left out")
  })
  it("lists permissions in order", () => {
    expect(permissionList(["HR_READ", "HR_MANAGE"])).toBe("HR_READ, HR_MANAGE")
    expect(permissionList(undefined as never)).toBe("")
  })
})
