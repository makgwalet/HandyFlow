import { describe, it, expect } from "vitest"
import { cleanActivity, isActivity, toneColour, visibleActivity, whenLabel } from "./activity.logic"

const ev = (at: string, kind = "ISSUED", title = "Issued") => ({ at, kind, title, detail: null, amount: null, tone: "info" })

describe("invoice activity", () => {
  it("keeps only well-formed entries, newest first", () => {
    const out = cleanActivity([ev("2026-11-01T08:00:00Z"), null, { foo: 1 }, ev("2026-11-03T08:00:00Z", "PAID", "Paid"), "x"])
    expect(out.map(e => e.kind)).toEqual(["PAID", "ISSUED"])
  })
  it("treats a reply that is not a list as empty", () => {
    expect(cleanActivity(undefined)).toEqual([])
    expect(cleanActivity({ data: [] })).toEqual([])
  })
  it("recognises an entry", () => {
    expect(isActivity(ev("2026-11-01T08:00:00Z"))).toBe(true)
    expect(isActivity({ at: 1, title: "x", kind: "k" })).toBe(false)
  })
  it("colours by tone", () => {
    expect(toneColour("good")).toContain("success")
    expect(toneColour("bad")).toContain("danger")
    expect(toneColour("info")).toContain("faint")
  })
  it("shows the date and time in South African time", () => {
    expect(whenLabel("2026-11-03T12:05:00Z")).toMatch(/3 Nov 2026,\s*14:05/)
    expect(whenLabel("nonsense")).toBe("—")
  })
  it("shows the latest six until asked for all", () => {
    const all = Array.from({ length: 9 }, (_, i) => ev(`2026-11-0${i + 1}T08:00:00Z`))
    expect(visibleActivity(all, false)).toHaveLength(6)
    expect(visibleActivity(all, true)).toHaveLength(9)
  })
})
