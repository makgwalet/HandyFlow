import { describe, expect, it } from "vitest"
import { has, lineText, picksFor, problem, sameSet, toPicks, toggle, type Line, type Pick } from "./entityScope.logic"

const e = (id: string, u: string | null = null): Pick => ({ legalEntityId: id, businessUnitId: u })

describe("toggle", () => {
  it("adds and removes a line", () => {
    const a = toggle([], e("e1"))
    expect(has(a, e("e1"))).toBe(true)
    expect(toggle(a, e("e1"))).toEqual([])
  })
  it("ticking a whole entity drops its unit lines", () => {
    expect(toggle([e("e1", "u1"), e("e1", "u2"), e("e2")], e("e1"))).toEqual([e("e2"), e("e1")])
  })
  it("ticking a unit drops the whole-entity line but keeps other units", () => {
    expect(toggle([e("e1"), e("e1", "u2")], e("e1", "u1"))).toEqual([e("e1", "u2"), e("e1", "u1")])
  })
  it("leaves other entities alone", () => {
    expect(toggle([e("e2", "u9")], e("e1", "u1"))).toEqual([e("e2", "u9"), e("e1", "u1")])
  })
})

describe("saving", () => {
  it("assigned needs a line", () => { expect(problem("ASSIGNED", [])).toMatch(/at least one/); expect(problem("ASSIGNED", [e("e1")])).toBeNull() })
  it("the other modes need none", () => { expect(problem("GROUP_WIDE", [])).toBeNull(); expect(problem("UNASSIGNED", [])).toBeNull() })
  it("only the specific mode sends lines", () => { expect(picksFor("GROUP_WIDE", [e("e1")])).toEqual([]); expect(picksFor("ASSIGNED", [e("e1")])).toEqual([e("e1")]) })
  it("compares as sets", () => { expect(sameSet([e("a"), e("b")], [e("b"), e("a")])).toBe(true); expect(sameSet([e("a")], [e("b")])).toBe(false) })
})

describe("display", () => {
  const l = (unit: string | null): Line => ({ legalEntityId: "e1", legalName: "Acme", businessUnitId: unit ? "u1" : null, businessUnitName: unit })
  it("names the whole entity or a unit", () => { expect(lineText(l(null))).toBe("Acme (whole entity)"); expect(lineText(l("Payroll"))).toBe("Acme · Payroll") })
  it("turns lines into picks", () => { expect(toPicks([l("Payroll")])).toEqual([{ legalEntityId: "e1", businessUnitId: "u1" }]) })
})
