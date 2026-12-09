import { describe, expect, it } from "vitest"
import { formProblem, nextStatuses, registrationText, toBody, unitsOf, type EntityForm, type LegalEntity } from "./entities.logic"

const form = (o: Partial<EntityForm> = {}): EntityForm => ({ legalName: "Acme (Pty) Ltd", entityType: "COMPANY", country: "za", registrationNumber: "2019/1", vat: "", ...o })

describe("entity form", () => {
  it("accepts a complete form", () => expect(formProblem(form())).toBeNull())
  it("needs a name", () => expect(formProblem(form({ legalName: " " }))).toMatch(/legal name/))
  it("needs a two-letter country", () => expect(formProblem(form({ country: "ZAF" }))).toMatch(/two-letter/))
  it("a number needs its country", () => expect(formProblem(form({ country: "" }))).toMatch(/country/))
  it("a tax reference needs its country", () => expect(formProblem(form({ country: "", registrationNumber: "", vat: "123" }))).toMatch(/country/))
  it("allows no registration at all", () => expect(formProblem(form({ country: "", registrationNumber: "" }))).toBeNull())
  it("builds the body with an upper case country and a VAT reference", () => {
    const b = toBody(form({ vat: " 4123 " }))
    expect(b.registrationCountry).toBe("ZA")
    expect(b.taxReferences).toEqual([{ country: "ZA", type: "VAT", reference: "4123" }])
  })
  it("sends nulls for blanks", () => {
    const b = toBody(form({ country: "", registrationNumber: "" }))
    expect(b.registrationCountry).toBeNull(); expect(b.registrationNumber).toBeNull(); expect(b.taxReferences).toEqual([])
  })
})

describe("status moves", () => {
  it("lists the moves", () => { expect(nextStatuses("ACTIVE")).toEqual(["DORMANT", "DISSOLVED", "SOLD"]); expect(nextStatuses("DORMANT")).toEqual(["ACTIVE", "DISSOLVED", "SOLD"]) })
  it("final states have none", () => { expect(nextStatuses("DISSOLVED")).toEqual([]); expect(nextStatuses("SOLD")).toEqual([]) })
})

describe("display", () => {
  const e = { registrationCountry: "GB", registrationNumber: "01234567" } as LegalEntity
  it("shows country and number", () => expect(registrationText(e)).toBe("GB 01234567"))
  it("says when there is none", () => expect(registrationText({ registrationCountry: null, registrationNumber: null } as LegalEntity)).toBe("No registration number"))
  it("picks the units of one entity", () => expect(unitsOf([{ legalEntityId: "a" }, { legalEntityId: "b" }] as any, "a")).toHaveLength(1))
})

import { assignProblem, assignmentsOn, assignmentText, scopeChoices, type Assignment } from "./entities.logic"

describe("assignments", () => {
  const e = { id: "e1" } as LegalEntity
  const units = [{ id: "u1", legalEntityId: "e1", name: "Payroll", status: "ACTIVE" }, { id: "u2", legalEntityId: "e1", name: "Old", status: "INACTIVE" }, { id: "u3", legalEntityId: "e2", name: "Other", status: "ACTIVE" }] as any
  const a = (o: Partial<Assignment> = {}): Assignment => ({ id: "a1", userId: "p1", userName: "Thandi", scopeType: "LEGAL_ENTITY", scopeId: "e1", scopeName: "Acme", roleLabel: null, ...o })

  it("offers the entity and its active units only", () => {
    expect(scopeChoices(e, units).map(c => c.id)).toEqual(["e1", "u1"])
  })
  it("finds assignments by scope", () => {
    expect(assignmentsOn([a(), a({ id: "a2", scopeId: "u9" })], ["e1", "u1"])).toHaveLength(1)
  })
  it("describes an assignment", () => {
    expect(assignmentText(a({ roleLabel: "Lead" }))).toBe("Thandi (Lead) · Whole legal entity")
    expect(assignmentText(a({ scopeType: "BUSINESS_UNIT", scopeId: "u1", scopeName: "Payroll" }))).toBe("Thandi · Payroll")
  })
  it("refuses a missing person, a missing scope and a repeat", () => {
    const scope = scopeChoices(e, units)[0]
    expect(assignProblem("", scope, [])).toMatch(/person/)
    expect(assignProblem("p1", undefined, [])).toMatch(/assigned to/)
    expect(assignProblem("p1", scope, [a()])).toMatch(/already/)
    expect(assignProblem("p2", scope, [a()])).toBeNull()
  })
})
