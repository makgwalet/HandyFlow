import { describe, expect, it } from "vitest"
import { BOX_ROWS, ENTRY_KEYS, FIELDS, emptyForm, formFromEntries, formProblem, isDirty, parseEntry, payloadFromForm, payableText, reopenProblem } from "./vat201.logic"

describe("reading an amount", () => {
  it("blank is nothing", () => {
    expect(parseEntry("")).toEqual({ ok: true, value: null })
    expect(parseEntry("   ")).toEqual({ ok: true, value: null })
  })
  it("accepts rand and cents with a point or a South African comma, and spaces between thousands", () => {
    expect(parseEntry("1150.50")).toEqual({ ok: true, value: 1150.5 })
    expect(parseEntry("1 150,50")).toEqual({ ok: true, value: 1150.5 })
    expect(parseEntry("100")).toEqual({ ok: true, value: 100 })
    expect(parseEntry("100.100")).toEqual({ ok: true, value: 100.1 })
    expect(parseEntry("0")).toEqual({ ok: true, value: 0 })
  })
  it("refuses negatives, words, a third decimal and absurd sizes", () => {
    for (const bad of ["-5", "abc", "1.2.3", "R100", "10.001", "1e5", "99999999999999"]) expect(parseEntry(bad).ok, bad).toBe(false)
  })
})

describe("the entries form", () => {
  it("has a field for every entry, in the order of the return", () => {
    expect(FIELDS.map(f => f.key)).toEqual([...ENTRY_KEYS])
    expect(Object.keys(emptyForm())).toEqual([...ENTRY_KEYS])
  })
  it("shows saved amounts as rand and cents and blanks as blank", () => {
    const form = formFromEntries({ box1A: 1150, box12: 10.1, box2: null })
    expect(form.box1A).toBe("1150.00")
    expect(form.box12).toBe("10.10")
    expect(form.box2).toBe("")
    expect(form.box3).toBe("")
  })
  it("names the box that is wrong", () => {
    const form = emptyForm(); form.box5 = "-1"
    expect(formProblem(form)).toBe("Box 5 must be an amount in rand, not negative")
    form.box5 = ""; form.box16 = "1.234"
    expect(formProblem(form)).toBe("Box 16 is in rand and cents: use at most 2 decimal places")
    form.box16 = "12"
    expect(formProblem(form)).toBeNull()
  })
  it("sends blank as null and numbers as numbers", () => {
    const form = emptyForm(); form.box1A = "1 150,00"; form.box14 = "20"
    const p = payloadFromForm(form)
    expect(p.box1A).toBe(1150)
    expect(p.box14).toBe(20)
    expect(p.box1).toBeNull()
    expect(Object.keys(p)).toEqual([...ENTRY_KEYS])
  })
  it("knows when what is typed differs from what is saved", () => {
    const saved = { box1A: 1150 }
    expect(isDirty(formFromEntries(saved), saved)).toBe(false)
    const f = formFromEntries(saved); f.box1A = "1150"          // same amount typed another way
    expect(isDirty(f, saved)).toBe(false)
    f.box1A = "1151"
    expect(isDirty(f, saved)).toBe(true)
    const g = formFromEntries(saved); g.box2 = "5"
    expect(isDirty(g, saved)).toBe(true)
    const h = formFromEntries(saved); h.box1A = ""
    expect(isDirty(h, saved)).toBe(true)
    expect(isDirty(emptyForm(), null)).toBe(false)
  })
})

describe("the boxes", () => {
  it("lists every box of the return once, in order, with the three totals marked", () => {
    expect(BOX_ROWS.map(r => r.box)).toEqual(["1", "1A", "2", "2A", "3", "4", "4A", "5", "6", "7", "8", "9", "10", "11", "12", "13",
      "14", "14A", "15", "15A", "16", "17", "18", "19", "20"])
    expect(BOX_ROWS.filter(r => r.total).map(r => r.box)).toEqual(["13", "19", "20"])
    expect(new Set(BOX_ROWS.map(r => r.key)).size).toBe(BOX_ROWS.length)
  })
  it("says whether box 20 is payable or a refund", () => {
    expect(payableText(1050)).toBe("Payable to SARS")
    expect(payableText(0)).toBe("Payable to SARS")
    expect(payableText(-1)).toBe("Refund from SARS")
  })
})

describe("the reopen reason", () => {
  it("needs ten characters and at most five hundred", () => {
    expect(reopenProblem("")).not.toBeNull()
    expect(reopenProblem("too short")).not.toBeNull()
    expect(reopenProblem("A supplier invoice was missed")).toBeNull()
    expect(reopenProblem("x".repeat(501))).not.toBeNull()
  })
})
