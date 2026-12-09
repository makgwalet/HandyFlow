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

import { choiceKey, tagChoices, tagText, type Tag } from "./entityScope.logic"

describe("tagChoices", () => {
  const units = [
    { id: "u1", legalEntityId: "e1", name: "Retail", status: "ACTIVE" },
    { id: "u2", legalEntityId: "e1", name: "Old", status: "CLOSED" },
    { id: "u3", legalEntityId: "e2", name: "Other", status: "ACTIVE" },
  ]
  const line = (e: string, name: string, u: string | null = null, un: string | null = null) => ({ legalEntityId: e, legalName: name, businessUnitId: u, businessUnitName: un })
  it("a whole-entity line allows the entity and its active units only", () => {
    const c = tagChoices([line("e1", "Acme")], units)
    expect(c.map(x => x.text)).toEqual(["Acme (whole entity)", "Acme · Retail"])
  })
  it("a unit line allows just that unit", () => {
    const c = tagChoices([line("e1", "Acme", "u1", "Retail")], units)
    expect(c).toHaveLength(1)
    expect(c[0].businessUnitId).toBe("u1")
  })
  it("never lists the same choice twice", () => {
    expect(tagChoices([line("e1", "Acme"), line("e1", "Acme", "u1", "Retail")], units)).toHaveLength(2)
  })
  it("nothing in scope means nothing to choose", () => { expect(tagChoices([], units)).toEqual([]) })
})

describe("tagText and choiceKey", () => {
  const t = (over: Partial<Tag>): Tag => ({ kind: "WORKPAPER", id: "w", name: "f", legalEntityId: "e1", legalName: "Acme", businessUnitId: null, businessUnitName: null, ...over })
  it("reads the tag in words", () => {
    expect(tagText(undefined)).toBe("Not tagged")
    expect(tagText(t({}))).toBe("Acme (whole entity)")
    expect(tagText(t({ businessUnitId: "u1", businessUnitName: "Retail" }))).toBe("Acme · Retail")
  })
  it("keys a pick, and nothing for no tag", () => {
    expect(choiceKey({ legalEntityId: "e1", businessUnitId: "u1" })).toBe("e1|u1")
    expect(choiceKey(null)).toBe("")
  })
})
