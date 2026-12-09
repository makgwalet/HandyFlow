import { describe, expect, it } from "vitest"
import { canDeleteLine, lineDeletedMessage, canDiscard, canReverse, discardBody, discardedMessage, canUndo, canUnmatch, correctionReasonProblem, reasonBody, reversalNote, reverseBody, undoneMessage, unmatchedMessage } from "./correction.logic"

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
