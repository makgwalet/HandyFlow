import { describe, expect, it } from "vitest"
import { canEdit, editBody, editedMessage, formFromJournal, canDeleteLine, lineDeletedMessage, canDiscard, canReverse, discardBody, discardedMessage, canUndo, canUnmatch, correctionReasonProblem, reasonBody, reversalNote, reverseBody, undoneMessage, unmatchedMessage } from "./correction.logic"

describe("reasons and bodies", () => {
  it("needs ten characters", () => {
    expect(correctionReasonProblem("short")).not.toBeNull()
    expect(correctionReasonProblem("  too short ")).not.toBeNull()
    expect(correctionReasonProblem("Posted to the wrong client")).toBeNull()
  })
  it("sends a blank date as null and trims the reason", () => {
    expect(reverseBody("", " why not now ")).toEqual({ date: null, reason: "why not now" })
    expect(reverseBody("2026-03-05", "x")).toEqual({ date: "2026-03-05", reason: "x" })
    expect(reasonBody(" a reason ")).toEqual({ reason: "a reason" })
  })
})

describe("what can be corrected", () => {
  it("reverses only a posted journal that is neither a reversal nor already reversed", () => {
    expect(canReverse({ status: "POSTED" })).toBe(true)
    expect(canReverse({ status: "DRAFT" })).toBe(false)
    expect(canReverse({ status: "POSTED", reversesEntryId: "a" })).toBe(false)
    expect(canReverse({ status: "POSTED", reversedByEntryId: "b" })).toBe(false)
  })
  it("describes the link between a journal and its reversal", () => {
    const n = (id: string) => (id === "r1" ? "J-9" : null)
    expect(reversalNote({ status: "POSTED", reversedByEntryId: "r1" }, n)).toBe("Reversed by J-9")
    expect(reversalNote({ status: "POSTED", reversesEntryId: "zz" }, n)).toBe("Reversal of an earlier journal")
    expect(reversalNote({ status: "POSTED" }, n)).toBeNull()
  })
  it("offers undo only where the line made the journal", () => {
    expect(canUnmatch({ reconciled: true })).toBe(true)
    expect(canUnmatch({ reconciled: false })).toBe(false)
    expect(canUndo({ reconciled: true, bookedJournalId: "j" })).toBe(true)
    expect(canUndo({ reconciled: true, bookedJournalId: null })).toBe(false)
    expect(canUndo({ reconciled: false, bookedJournalId: "j" })).toBe(false)
  })
  it("tells the person to sign the reconciliation again when the server says so", () => {
    expect(unmatchedMessage("Check it and sign it off again.")).toContain("sign it off again")
    expect(unmatchedMessage("")).toBe("Match removed. The journal was left as it is.")
    expect(undoneMessage("J-12", "")).toBe("Categorisation undone and reversed as J-12.")
  })
})

describe("deleting a draft", () => {
  it("only drafts", () => { expect(canDiscard({ status: "DRAFT" })).toBe(true); expect(canDiscard({ status: "POSTED" })).toBe(false) })
  it("reason is optional", () => { expect(discardBody("  ")).toEqual({ reason: null }); expect(discardBody(" Wrong date ")).toEqual({ reason: "Wrong date" }) })
  it("message", () => { expect(discardedMessage("J-5")).toMatch(/Draft J-5 deleted/); expect(discardedMessage(null)).toMatch(/Draft journal deleted/) })
})

describe("deleting a bank line", () => {
  it("only an unmatched line", () => { expect(canDeleteLine({ reconciled: false })).toBe(true); expect(canDeleteLine({ reconciled: true })).toBe(false) })
  it("message mentions the balance and any advice", () => {
    expect(lineDeletedMessage()).toMatch(/balance after each later line/)
    expect(lineDeletedMessage("Sign it off again.")).toMatch(/Sign it off again\.$/)
  })
})

describe("editing a draft journal", () => {
  const draft = { status: "DRAFT", entryDate: "2026-10-01", description: null, reference: null, lines: [{ accountId: "a1", description: null, debitAmount: 500, creditAmount: 0 }, { accountId: "a2", description: "Sale", debitAmount: 0, creditAmount: 500 }] }
  it("is for drafts only", () => { expect(canEdit({ status: "DRAFT" })).toBe(true); expect(canEdit({ status: "POSTED" })).toBe(false) })
  it("fills the form from the draft, with blanks for a nil side and empty words", () => {
    expect(formFromJournal(draft)).toEqual({ date: "2026-10-01", description: "", reference: "", lines: [
      { accountId: "a1", description: "", debit: "500", credit: "" }, { accountId: "a2", description: "Sale", debit: "", credit: "500" }] })
  })
  it("sends trimmed words, nulls for empty ones, numbers for amounts, and no client", () => {
    const b = editBody("2026-10-02", "  Rent ", " ", [{ accountId: "a1", description: " ", debit: "450.50", credit: "" }, { accountId: "", description: "", debit: "", credit: "" }, { accountId: "a2", description: "", debit: "", credit: "450.50" }])
    expect(b).toEqual({ entryDate: "2026-10-02", description: "Rent", reference: null, lines: [
      { accountId: "a1", description: null, debitAmount: 450.5, creditAmount: 0 }, { accountId: "a2", description: null, debitAmount: 0, creditAmount: 450.5 }] })
    expect("clientId" in b).toBe(false)
  })
  it("says what happened", () => { expect(editedMessage("J-7")).toBe("Draft J-7 updated."); expect(editedMessage(null)).toBe("Draft journal updated.") })
})
