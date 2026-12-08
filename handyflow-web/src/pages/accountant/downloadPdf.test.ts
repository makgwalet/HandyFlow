import { describe, it, expect } from "vitest"
import { fileNameFrom } from "./downloadPdf"

describe("fileNameFrom", () => {
  it("prefers the UTF-8 name", () => {
    expect(fileNameFrom(`attachment; filename="FN-1 S_n.pdf"; filename*=UTF-8''FN-1%20S%C5%8Dn.pdf`, "x.pdf")).toBe("FN-1 Sōn.pdf")
  })
  it("uses the plain name when there is no UTF-8 one", () => {
    expect(fileNameFrom(`attachment; filename="Statement 2026-12-07 Lethabo.pdf"`, "x.pdf")).toBe("Statement 2026-12-07 Lethabo.pdf")
  })
  it("falls back when the header is missing or not exposed", () => {
    expect(fileNameFrom(undefined, "FN-2026-0001.pdf")).toBe("FN-2026-0001.pdf")
  })
})
