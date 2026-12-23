import { readFileSync } from "node:fs"
import { describe, expect, it } from "vitest"
import { COMMISSION_TONE } from "./commission.logic"

describe("commission status colours", () => {
  it("colours the status the server really sends for a part-paid invoice", () => {
    expect(COMMISSION_TONE["PARTIAL"]).toBe("warning")
  })
  it("still colours the older spelling", () => {
    expect(COMMISSION_TONE["PARTIALLY_PAID"]).toBe("warning")
  })
  it("has a colour for every status the server can send", () => {
    for (const s of ["DRAFT", "SENT", "PARTIAL", "PAID"]) expect(COMMISSION_TONE[s]).toBeDefined()
  })
})

import { vatRateProblem } from "./commission.logic"
describe("vat rate entry", () => {
  it("accepts 0 and a normal rate", () => { expect(vatRateProblem("0")).toBeNull(); expect(vatRateProblem(" 15 ")).toBeNull(); expect(vatRateProblem("100")).toBeNull() })
  it("refuses empty, negative, too big and words", () => {
    for (const bad of ["", "  ", "-1", "100.1", "abc"]) expect(vatRateProblem(bad)).not.toBeNull()
  })
})

import { agreementProblem } from "./commission.logic"
describe("agreement entry", () => {
  const ok = { insurerId: "i1", ratePct: "12.5", from: "2026-01-01", to: "" }
  it("accepts a normal agreement with no end date", () => { expect(agreementProblem(ok)).toBeNull(); expect(agreementProblem({ ...ok, ratePct: "0" })).toBeNull() })
  it("needs an insurer, a rate and a start", () => {
    expect(agreementProblem({ ...ok, insurerId: "" })).not.toBeNull()
    expect(agreementProblem({ ...ok, ratePct: "" })).not.toBeNull()
    expect(agreementProblem({ ...ok, from: "" })).not.toBeNull()
  })
  it("keeps the rate between 0 and 100", () => {
    expect(agreementProblem({ ...ok, ratePct: "100.5" })).not.toBeNull()
    expect(agreementProblem({ ...ok, ratePct: "-1" })).not.toBeNull()
    expect(agreementProblem({ ...ok, ratePct: "x" })).not.toBeNull()
  })
  it("refuses an end before the start", () => { expect(agreementProblem({ ...ok, to: "2025-12-31" })).not.toBeNull(); expect(agreementProblem({ ...ok, to: "2026-01-01" })).toBeNull() })
})

import { activationMessage, bankAccountLabel } from "./commission.logic"
describe("activation and bank wording", () => {
  it("says an invoice was raised when there is a premium", () => expect(activationMessage("activated", 1200)).toBe("Policy activated — commission invoice raised"))
  it("says no invoice was raised with no premium", () => {
    expect(activationMessage("activated", 0)).toContain("no commission invoice was raised")
    expect(activationMessage("renewed", null)).toBe("Policy renewed — no commission invoice was raised because the premium is zero")
  })
  it("flags a bank account not linked to the ledger", () => {
    expect(bankAccountLabel({ name: "FNB", linked: true })).toBe("FNB")
    expect(bankAccountLabel({ name: "FNB", linked: false })).toBe("FNB (not linked to the ledger)")
  })
})

import { creditProblem } from "./commission.logic"
describe("creditProblem", () => {
  it("accepts a credit within the balance with a reason", () => expect(creditProblem(100, "100.00", "Policy cancelled")).toBeNull())
  it("refuses zero, blank and negative amounts", () => {
    for (const a of ["", "0", "-5", "abc"]) expect(creditProblem(100, a, "Policy cancelled")).not.toBeNull()
  })
  it("refuses more than the balance and more than cents", () => {
    expect(creditProblem(100, "100.01", "Policy cancelled")).toMatch(/more than the balance/)
    expect(creditProblem(100, "10.005", "Policy cancelled")).toMatch(/cents/)
  })
  it("needs a reason of 5 characters, at most 300, with no identity number", () => {
    expect(creditProblem(100, "10", "abcd")).not.toBeNull()
    expect(creditProblem(100, "10", "x".repeat(300))).toBeNull()
    expect(creditProblem(100, "10", "x".repeat(301))).not.toBeNull()
    expect(creditProblem(100, "10", "client 8001015009087 refund")).toMatch(/identity/)
  })
})

//
describe("credit note screen wiring", () => {
  const tab = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/CommissionTab.tsx`, "utf8")
  it("offers the credit only to writers on an invoice with a balance, and asks the server", () => {
    expect(tab).toContain("canWrite && i.balance > 0 && <>")
    expect(tab).toContain("setCrediting(i)")
    expect(tab).toContain("/credit-notes")
    expect(tab).toContain("creditProblem(i.balance, amount, reason)")
  })
  it("colours a credited invoice", () => expect(COMMISSION_TONE.CREDITED).toBe("neutral"))
})

import { creditPrefill } from "./commission.logic"
describe("creditPrefill", () => {
  it("fills what is owing and a reason for a cancelled or lapsed policy", () => {
    expect(creditPrefill("CANCELLED", 115)).toEqual({ amount: "115.00", reason: "Policy cancelled" })
    expect(creditPrefill("LAPSED", 40.5)).toEqual({ amount: "40.50", reason: "Policy lapsed" })
  })
  it("fills nothing otherwise", () => {
    expect(creditPrefill(undefined, 100)).toEqual({ amount: "", reason: "" })
    expect(creditPrefill("ACTIVE", 100)).toEqual({ amount: "", reason: "" })
    expect(creditPrefill("CANCELLED", 0).amount).toBe("")
  })
  it("passes the check the dialog applies, and still needs a click to issue", () => {
    const p = creditPrefill("CANCELLED", 115)
    expect(creditProblem(115, p.amount, p.reason)).toBeNull()
    const tab = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/CommissionTab.tsx`, "utf8")
    expect(tab).toContain("setPrefill(creditPrefill(flagged.get(i.id), i.balance))")
    expect(tab).toContain("useState(initial.amount)")
    expect(tab.match(/\/credit-notes`, \{/g)?.length).toBe(1)
  })
})

import { CREDIT_ON_CANCEL_NOTE, cancelCreditNote } from "./commission.logic"
describe("credit on cancel", () => {
  const vat = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/VatSetting.tsx`, "utf8")
  it("says what it does and what it does not do", () => {
    expect(CREDIT_ON_CANCEL_NOTE).toMatch(/still owing/)
    expect(CREDIT_ON_CANCEL_NOTE).toMatch(/already paid is not touched/)
    expect(CREDIT_ON_CANCEL_NOTE).toMatch(/Off unless you turn it on/)
    expect(cancelCreditNote(false)).toBe("")
    expect(cancelCreditNote(true)).toMatch(/credit/)
  })
  it("the settings screen sends the choice, off by default", () => {
    expect(vat).toMatch(/\[creditOn, setCreditOn\] = useState\(false\)/)
    expect(vat).toMatch(/creditOnCancel: creditOn/)
    expect(vat).toMatch(/setCreditOn\(!!data\.creditOnCancel\)/)
  })
})

import { cancelIntro } from "./commission.logic"
describe("cancel dialog wording", () => {
  it("keeps the old words when the switch is off and says what will happen when on", () => {
    expect(cancelIntro(false)).toMatch(/commission invoice is not changed/)
    expect(cancelIntro(true)).toMatch(/credit note is raised for what is still owing/)
    expect(cancelIntro(true)).not.toMatch(/not changed/)
  })
  it("the policy screen asks the server and reads only a strict true", () => {
    const t = readFileSync(`${process.cwd()}/src/pages/insurance-brokerage/PoliciesTab.tsx`, "utf8")
    expect(t).toMatch(/creditOnCancel\?: boolean/)
    expect(t).toMatch(/\.creditOnCancel === true/)
    expect(t).toMatch(/intro=\{cancelIntro\(creditOn\.data === true\)\}/)
  })
})
