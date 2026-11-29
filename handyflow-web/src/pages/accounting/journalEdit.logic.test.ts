import { describe, expect, it } from "vitest"
import { isEditable, toForm, type EditableJournal } from "./journalEdit.logic"

const draft = (o: Partial<EditableJournal> = {}): EditableJournal => ({
  id: "1", status: "DRAFT", createdBy: "u1", reversesEntryId: null, entryDate: "2026-10-01T00:00:00", description: "Rent", reference: "R1", entryType: "MANUAL",
  lines: [{ accountId: "a", description: "Rent", debitAmount: 100, creditAmount: 0, costCentreId: "cc" }, { accountId: "b", description: "", debitAmount: 0, creditAmount: 100 }], ...o })

describe("journal edit logic", () => {
  it("only a draft a person made can be edited", () => {
    expect(isEditable(draft())).toBe(true)
    expect(isEditable(draft({ status: "POSTED" }))).toBe(false)
    expect(isEditable(draft({ createdBy: null }))).toBe(false)
    expect(isEditable(draft({ reversesEntryId: "x" }))).toBe(false)
  })
  it("fills the form from the draft, blank where there is no amount", () => {
    const f = toForm(draft())
    expect(f.form).toEqual({ entryDate: "2026-10-01", description: "Rent", reference: "R1", entryType: "MANUAL" })
    expect(f.lines).toEqual([
      { tempId: "1", accountId: "a", description: "Rent", debit: "100", credit: "", costCentreId: "cc" },
      { tempId: "2", accountId: "b", description: "", debit: "", credit: "100", costCentreId: undefined },
    ])
  })
})
