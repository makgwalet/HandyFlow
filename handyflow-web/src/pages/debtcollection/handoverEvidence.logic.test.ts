import { describe, it, expect } from "vitest"
import { toggleId, sameSelection, missingFromCase, sizeText, prettyPackage, evidenceHint } from "./handoverEvidence.logic"

describe("handoverEvidence.logic", () => {
  it("toggles an id on and off", () => { expect(toggleId(["a"], "b")).toEqual(["a", "b"]); expect(toggleId(["a", "b"], "a")).toEqual(["b"]) })
  it("compares selections regardless of order", () => { expect(sameSelection(["a", "b"], ["b", "a"])).toBe(true); expect(sameSelection(["a"], ["a", "b"])).toBe(false) })
  it("finds chosen ids that are no longer on the case", () => { expect(missingFromCase(["a", "z"], [{ id: "a", fileName: "x", evidenceType: "t" }])).toEqual(["z"]) })
  it("describes sizes", () => { expect(sizeText(500)).toBe("500 B"); expect(sizeText(2048)).toBe("2 KB"); expect(sizeText(3 * 1024 * 1024)).toBe("3.0 MB"); expect(sizeText(undefined)).toBe("") })
  it("pretty-prints a package from a string or object, and survives junk", () => {
    expect(prettyPackage('{"a":1}')).toBe('{\n  "a": 1\n}')
    expect(prettyPackage({ a: 1 })).toBe('{\n  "a": 1\n}')
    expect(prettyPackage("not json")).toBe("not json")
  })
  it("explains an empty list", () => { expect(evidenceHint(0)).toMatch(/no evidence/); expect(evidenceHint(2)).toMatch(/Tick/) })
})
