import { describe, it, expect } from "vitest"
import { CREDIT_NOTE_NOTE, claimStatus, creditNoteProblem, creditableOnVisit, totalCredited, isOwed, methodLabel, refundCounts, refundListNote, refundProblem, refundable, totalCounted, totalHandedBack } from "./accountView"

describe("account wording", () => {
  it("names each claim state in plain words and shows an unknown one as words", () => {
    expect(claimStatus("NOT_BILLED").label).toBe("Not billed yet")
    expect(claimStatus("PARTIAL").label).toBe("Scheme part-paid")
    expect(claimStatus("ON_HOLD").label).toBe("on hold")
  })
  it("does not count rejected, voided or unbilled visits as owed", () => {
    expect(isOwed("ACCEPTED")).toBe(true); expect(isOwed("DRAFT")).toBe(true)
    expect(isOwed("REJECTED")).toBe(false); expect(isOwed("VOIDED")).toBe(false); expect(isOwed("NOT_BILLED")).toBe(false)
  })
  it("labels payment methods", () => { expect(methodLabel("EFT")).toBe("EFT"); expect(methodLabel("CASH")).toBe("Cash"); expect(methodLabel("VOUCHER")).toBe("VOUCHER") })
})

import { onAccountNote, owedOnVisit, payTowardsLabel, payableVisits, type Account, type AccountVisit } from "./accountView"
describe("what each visit still owes (0190)", () => {
  const v = (o: Partial<AccountVisit> = {}): AccountVisit => ({ consultationId: "c", claimId: "k", visitDate: "2026-09-01T08:00:00Z", claimStatus: "SUBMITTED", patientPortion: 100, paidAgainstVisit: 0, ...o })
  it("is the patient's share less what has been linked, never negative", () => {
    expect(owedOnVisit(v())).toBe(100)
    expect(owedOnVisit(v({ paidAgainstVisit: 40 }))).toBe(60)
    expect(owedOnVisit(v({ paidAgainstVisit: 150 }))).toBe(0)
    expect(owedOnVisit(v({ patientPortion: 10.1, paidAgainstVisit: 0.2 }))).toBe(9.9)
  })
  it("is nothing for an unbilled, rejected or voided visit", () => {
    expect(owedOnVisit(v({ claimId: null, claimStatus: "NOT_BILLED" }))).toBe(0)
    expect(owedOnVisit(v({ claimStatus: "REJECTED" }))).toBe(0)
    expect(owedOnVisit(v({ claimStatus: "VOIDED" }))).toBe(0)
  })
  it("lists only visits that owe, oldest first", () => {
    const acc = { visits: [v({ claimId: "b", visitDate: "2026-09-05T08:00:00Z" }), v({ claimId: "paid", paidAgainstVisit: 100 }), v({ claimId: "a", visitDate: "2026-09-02T08:00:00Z" })] } as Account
    expect(payableVisits(acc).map(x => x.claimId)).toEqual(["a", "b"])
  })
  it("labels a visit with its date, reason and what it owes", () => {
    expect(payTowardsLabel(v({ chiefComplaint: "Cough", paidAgainstVisit: 20 }), d => d.slice(0, 10), n => `R${n}`)).toBe("2026-09-01 · Cough · owes R80")
  })
  it("notes money that no visit carries", () => {
    expect(onAccountNote({ paidOnAccount: 0 } as Account)).toBe("")
    expect(onAccountNote({} as Account)).toBe("")
    expect(onAccountNote({ paidOnAccount: 150 } as Account)).toContain("not linked to a visit")
  })
})

describe("refunds", () => {
  const pay = { id: "pay1", method: "CASH", amount: 150 }
  const back = (amount: number, paymentId = "pay1") => ({ id: `r${amount}${paymentId}`, paymentId, amount })
  it("can hand back what was paid less what has gone back already, never below zero", () => {
    expect(refundable(pay, [])).toBe(150)
    expect(refundable(pay, [back(50)])).toBe(100)
    expect(refundable(pay, [back(50), back(100)])).toBe(0)
    expect(refundable(pay, [back(200)])).toBe(0)
    expect(refundable(pay, [back(50, "other")])).toBe(150)
    expect(refundable({ ...pay, amount: 0.3 }, [back(0.1)])).toBe(0.2)
  })
  it("adds up everything handed back in whole cents", () => {
    expect(totalHandedBack([])).toBe(0)
    expect(totalHandedBack([back(0.1), back(0.2)])).toBe(0.3)
    expect(totalHandedBack([back(50), back(25.5, "x")])).toBe(75.5)
  })
  const ok = { amount: "50", bankAccountId: "b1", reason: "Overpaid by mistake" }
  it("accepts a good refund and says what is wrong with a bad one", () => {
    expect(refundProblem(ok, 150)).toBeNull()
    expect(refundProblem({ ...ok, amount: "150" }, 150)).toBeNull()
    expect(refundProblem({ ...ok, amount: "" }, 150)).toMatch(/amount/)
    expect(refundProblem({ ...ok, amount: "0" }, 150)).toMatch(/more than zero/)
    expect(refundProblem({ ...ok, amount: "-5" }, 150)).toMatch(/more than zero/)
    expect(refundProblem({ ...ok, amount: "10.005" }, 150)).toMatch(/two decimal/)
    expect(refundProblem({ ...ok, amount: "150.01" }, 150)).toMatch(/At most 150/)
    expect(refundProblem({ ...ok, bankAccountId: "" }, 150)).toMatch(/bank account/)
    expect(refundProblem({ ...ok, reason: "short" }, 150)).toMatch(/at least 10/)
    expect(refundProblem({ ...ok, reason: "   short   " }, 150)).toMatch(/at least 10/)
    expect(refundProblem({ ...ok, reason: "x".repeat(501) }, 150)).toMatch(/at most 500/)
    expect(refundProblem({ ...ok, reason: "x".repeat(500) }, 150)).toBeNull()
    expect(refundProblem({ ...ok, amount: "0.1" }, 0.1)).toBeNull()
  })
})

describe("refunds that count against what was paid (1005)", () => {
  const r = (counted: number | null | undefined, amount = 50) => ({ id: "x" + String(counted), paymentId: "p", amount, counted })
  it("counts a refund only when the server says part of it was taken off", () => {
    expect(refundCounts(r(50))).toBe(true)
    expect(refundCounts(r(0.01))).toBe(true)
    expect(refundCounts(r(0))).toBe(false)
    expect(refundCounts(r(null))).toBe(false)
    expect(refundCounts(r(undefined))).toBe(false)
  })
  it("adds up what was taken off", () => {
    expect(totalCounted([r(50), r(0), r(10.1), r(null)])).toBe(60.1)
    expect(totalCounted([])).toBe(0)
  })
  it("words the note for none, all and some", () => {
    expect(refundListNote([r(0), r(null)])).toBe("Shown for the record. It does not change the figures above.")
    expect(refundListNote([r(50), r(20, 20)])).toBe("Money handed back is taken off what the patient paid, so it is already in the figures above.")
    expect(refundListNote([r(50), r(0)])).toMatch(/Older refunds are shown for the record only/)
  })
})

describe("credit notes", () => {
  const v = (o: any = {}) => ({ consultationId: "c", claimId: "k", claimStatus: "ACCEPTED", patientPortion: 100, ...o })
  it("can credit up to the visit's patient portion, and nothing on a visit with no claim, a rejected or a voided one", () => {
    expect(creditableOnVisit(v())).toBe(100)
    expect(creditableOnVisit(v({ patientPortion: 80.5 }))).toBe(80.5)
    expect(creditableOnVisit(v({ patientPortion: null }))).toBe(0)
    expect(creditableOnVisit(v({ patientPortion: -5 }))).toBe(0)
    expect(creditableOnVisit(v({ claimId: null }))).toBe(0)
    expect(creditableOnVisit(v({ claimStatus: "REJECTED" }))).toBe(0)
    expect(creditableOnVisit(v({ claimStatus: "VOIDED" }))).toBe(0)
    expect(creditableOnVisit(v({ claimStatus: "NOT_BILLED" }))).toBe(0)
  })
  it("says in plain words why a credit note cannot be saved yet", () => {
    const ok = { amount: "40", reason: "Billed twice by mistake" }
    expect(creditNoteProblem(ok, 100)).toBeNull()
    expect(creditNoteProblem({ ...ok, amount: "100" }, 100)).toBeNull()
    expect(creditNoteProblem({ ...ok, amount: "" }, 100)).toMatch(/Type the amount/)
    expect(creditNoteProblem({ ...ok, amount: "0" }, 100)).toMatch(/Type the amount/)
    expect(creditNoteProblem({ ...ok, amount: "-3" }, 100)).toMatch(/Type the amount/)
    expect(creditNoteProblem({ ...ok, amount: "1.005" }, 100)).toMatch(/two decimal places/)
    expect(creditNoteProblem({ ...ok, amount: "100.01" }, 100)).toMatch(/At most 100.00 can still be credited/)
    expect(creditNoteProblem({ ...ok, reason: "short" }, 100)).toMatch(/at least 10 characters/)
    expect(creditNoteProblem({ ...ok, reason: "   too short " }, 100)).toMatch(/at least 10/)
    expect(creditNoteProblem({ ...ok, reason: "x".repeat(501) }, 100)).toMatch(/at most 500/)
    expect(creditNoteProblem({ ...ok, reason: "x".repeat(500) }, 100)).toBeNull()
  })
  it("adds up what was credited in cents and keeps the note about the reason", () => {
    expect(totalCredited([])).toBe(0)
    expect(totalCredited([{ id: "1", label: "PCN-000001", claimId: "k", amount: 0.1 }, { id: "2", label: "PCN-000002", claimId: "k", amount: 0.2 }])).toBe(0.3)
    expect(CREDIT_NOTE_NOTE).toMatch(/not printed/)
  })
})
