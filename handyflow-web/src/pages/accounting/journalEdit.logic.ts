/** Editing a draft journal. Pure; the server applies the same rules and decides. */

export interface EditableJournal {
  id: string; status: string; createdBy: string | null; reversesEntryId?: string | null
  entryDate: string; description: string; reference: string; entryType: string
  lines: { accountId: string; description: string; debitAmount: number; creditAmount: number; costCentreId?: string | null }[]
}

/**
 * A draft a person made. A system draft (no maker) is the record of a business event, and a drafted reversal must stay equal
 * and opposite to what it reverses: neither is edited.
 */
export function isEditable(j: Pick<EditableJournal, "status" | "createdBy" | "reversesEntryId">): boolean {
  return j.status === "DRAFT" && !!j.createdBy && !j.reversesEntryId
}

export interface FormLine { tempId: string; accountId: string; description: string; debit: string; credit: string; costCentreId?: string }

const amount = (n: number) => (n > 0 ? String(n) : "")

/** The form the New Journal Entry modal shows, filled from an existing draft. */
export function toForm(j: EditableJournal): { form: { entryDate: string; description: string; reference: string; entryType: string }; lines: FormLine[] } {
  return {
    form: { entryDate: j.entryDate.slice(0, 10), description: j.description ?? "", reference: j.reference ?? "", entryType: j.entryType || "MANUAL" },
    lines: j.lines.map((l, i) => ({
      tempId: String(i + 1), accountId: l.accountId, description: l.description ?? "",
      debit: amount(l.debitAmount), credit: amount(l.creditAmount), costCentreId: l.costCentreId ?? undefined,
    })),
  }
}
