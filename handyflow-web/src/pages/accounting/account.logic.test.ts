import { describe, expect, it } from "vitest"
import { balanceText, canActivate, canChangeCode, canChangeType, canDeactivate, hasFigures, visible } from "./account.logic"

const a = (over: Partial<Parameters<typeof hasFigures>[0]> = {}) => ({ isSystem: false, active: true, openingBalance: 0, debit: 0, credit: 0, ...over })

describe("balanceText", () => {
  it("writes debit and credit balances and nothing for zero", () => {
    expect(balanceText(1234.5)).toMatch(/^R 1\D?234,50 Dr$/)
    expect(balanceText(-50)).toBe("R 50,00 Cr")
    expect(balanceText(0)).toBe("R 0.00")
    expect(balanceText(0.004)).toBe("R 0.00")
  })
})

describe("what is offered on an account", () => {
  it("an account with no figures can change type; one with any figure cannot", () => {
    expect(canChangeType(a())).toBe(true)
    expect(canChangeType(a({ openingBalance: 10 }))).toBe(false)
    expect(canChangeType(a({ debit: 1 }))).toBe(false)
    expect(canChangeType(a({ credit: 1 }))).toBe(false)
  })
  it("a standard account can be neither re-typed, re-coded nor switched off", () => {
    const s = a({ isSystem: true })
    expect(canChangeType(s)).toBe(false)
    expect(canChangeCode(s)).toBe(false)
    expect(canDeactivate(s)).toBe(false)
    expect(canChangeCode(a())).toBe(true)
  })
  it("switching off is for an account that is on, switching on for one that is off", () => {
    expect(canDeactivate(a())).toBe(true)
    expect(canDeactivate(a({ active: false }))).toBe(false)
    expect(canActivate(a({ active: false }))).toBe(true)
    expect(canActivate(a())).toBe(false)
  })
})

describe("visible", () => {
  it("hides switched-off accounts unless asked", () => {
    const list = [{ id: 1, active: true }, { id: 2, active: false }]
    expect(visible(list, false).map(x => x.id)).toEqual([1])
    expect(visible(list, true).map(x => x.id)).toEqual([1, 2])
  })
})
