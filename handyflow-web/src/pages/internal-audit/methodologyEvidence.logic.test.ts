import { describe, it, expect } from "vitest"
import { countText, evidenceFor, evidenceText, linkable, type EvidenceRow } from "./methodologyEvidence.logic"

const row = (o: Partial<EvidenceRow> = {}): EvidenceRow => ({ itemId: "i1", workpaperId: "w1", fileName: "Stock count.xlsx", reviewStatus: "SIGNED_OFF", deleted: false, linkedBy: "Thandi", linkedAt: "2027-02-10T09:00:00Z", ...o })

describe("methodology evidence logic", () => {
  it("picks a requirement's links", () => {
    expect(evidenceFor([row(), row({ itemId: "i2", workpaperId: "w2" })], "i1")).toHaveLength(1)
    expect(evidenceFor(undefined, "i1")).toEqual([])
  })
  it("words a link, marking a deleted file", () => {
    expect(evidenceText(row())).toBe("Stock count.xlsx (signed off)")
    expect(evidenceText(row({ deleted: true }))).toBe("Stock count.xlsx (deleted)")
  })
  it("offers only files not already linked, in name order", () => {
    const files = [{ id: "w1", fileName: "b.pdf", reviewStatus: "DRAFT" }, { id: "w2", fileName: "a.pdf", reviewStatus: "DRAFT" }, { id: "w3", fileName: "c.pdf", reviewStatus: "DRAFT" }]
    expect(linkable(files, [row({ workpaperId: "w1" })], "i1").map(f => f.id)).toEqual(["w2", "w3"])
    expect(linkable(files, [row({ workpaperId: "w1" })], "i2").map(f => f.id)).toEqual(["w2", "w1", "w3"])
  })
  it("counts", () => {
    expect(countText(0)).toBe("No workpapers linked")
    expect(countText(1)).toBe("1 workpaper linked")
    expect(countText(3)).toBe("3 workpapers linked")
  })
})
