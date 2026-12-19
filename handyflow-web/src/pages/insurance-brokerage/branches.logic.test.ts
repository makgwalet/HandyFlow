import { describe, expect, it } from "vitest"
import { branchMap, branchName, branchRequest, branchScopeNote } from "./branches.logic"

describe("branch access wording", () => {
  it("says everyone sees everything while it is off", () => {
    expect(branchScopeNote(false, 5)).toBe("Everyone with access to this module sees every client, whichever branch they are in.")
  })
  it("explains who sees what once on, and that no branch means no clients", () => {
    const t = branchScopeNote(true, 0)
    expect(t).toContain("Admins and anyone given the 'see all clients' permission see every client")
    expect(t).toContain("A person with no branch sees no clients.")
    expect(t).not.toContain("in no branch yet")
  })
  it("counts clients in no branch, singular and plural", () => {
    expect(branchScopeNote(true, 1)).toContain("1 client is in no branch yet, so only admins and see-all holders can see it.")
    expect(branchScopeNote(true, 3)).toContain("3 clients are in no branch yet, so only admins and see-all holders can see them.")
  })
})

describe("names and lookups", () => {
  const branches = [{ id: "b1", name: "Cape Town" }]
  it("names the branch, or says none or retired", () => {
    expect(branchName("b1", branches)).toBe("Cape Town")
    expect(branchName(null, branches)).toBe("No branch")
    expect(branchName(undefined, branches)).toBe("No branch")
    expect(branchName("gone", branches)).toBe("Retired branch")
  })
  it("builds a lookup from client rows and from people rows", () => {
    expect(branchMap([{ clientId: "c1", branchLabelId: "b1" }, { userId: "u1", branchLabelId: "b2" }])).toEqual({ c1: "b1", u1: "b2" })
    expect(branchMap([])).toEqual({})
  })
  it("sends an empty choice as taking them out of the branch", () => {
    expect(branchRequest("")).toEqual({ branchLabelId: null })
    expect(branchRequest("b1")).toEqual({ branchLabelId: "b1" })
  })
})
