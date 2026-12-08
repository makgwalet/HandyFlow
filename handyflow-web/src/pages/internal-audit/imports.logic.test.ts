import { describe, expect, it } from "vitest"
import { batchText, fileProblem, kindLabel, previewText, sampleText, type Batch, type Preview } from "./imports.logic"

const prev = (extra: Partial<Preview> = {}): Preview => ({ ok: true, rows: 3, errors: [], tooManyErrors: false, samples: [], ...extra })

describe("imports", () => {
  it("checks the file before sending", () => {
    expect(fileProblem("", 0)).not.toBeNull()
    expect(fileProblem("bank.xlsx", 10)).not.toBeNull()
    expect(fileProblem("bank.CSV", 10)).toBeNull()
    expect(fileProblem("bank.csv", 2_000_001)).not.toBeNull()
  })
  it("words the preview", () => {
    expect(previewText(prev())).toBe("3 rows read, no problems. Nothing is imported until you choose Import.")
    expect(previewText(prev({ rows: 1 }))).toContain("1 row read")
    expect(previewText(prev({ ok: false, errors: ["Row 1: x"] }))).toBe("1 problem found. Fix the file and check it again; nothing was imported.")
    expect(previewText(prev({ ok: false, errors: ["a", "b"], tooManyErrors: true }))).toContain("stopped at the first ones")
  })
  it("words a batch and a sample", () => {
    const b: Batch = { id: "1", kind: "BANK", fileName: "march.csv", rows: 1, note: null, importedBy: "Sam", importedAt: "2026-12-08T10:00:00Z" }
    expect(batchText(b)).toBe("Bank payments · march.csv · 1 row · Sam, 2026-12-08")
    expect(kindLabel("JOURNAL")).toBe("Journals")
    expect(sampleText({ rowNo: 2, date: "2026-03-01", number: null, amount: "10.50", type: "DEBIT", description: "Rent", reference: null })).toBe("Row 2 · 2026-03-01 · 10.50 · DEBIT · Rent")
  })
})
