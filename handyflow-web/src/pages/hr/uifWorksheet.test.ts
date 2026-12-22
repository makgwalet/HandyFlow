import { describe, expect, it } from "vitest"
import { readFileSync } from "node:fs"
import { UIF_WORKSHEET_FAILED, UIF_WORKSHEET_HINT, uifWorksheetFile, uifWorksheetUrl } from "./uifWorksheet.logic"

describe("UIF worksheet", () => {
  it("names the endpoint and the file", () => {
    expect(uifWorksheetUrl("abc")).toBe("/api/v1/hr/emp201/abc/uif-worksheet")
    expect(uifWorksheetFile("2026-11")).toBe("UIF-worksheet-2026-11.csv")
  })
  it("says it is a worksheet, not the Department's file, and that it holds ID numbers", () => {
    expect(UIF_WORKSHEET_HINT).toMatch(/not the file the Department's system takes/)
    expect(UIF_WORKSHEET_HINT).toMatch(/ID numbers/)
    expect(UIF_WORKSHEET_FAILED).toMatch(/finalised/)
  })
  it("has a button beside each EMP201 on the SARS tab", () => {
    const src = readFileSync("src/pages/hr/SarsTab.tsx", "utf8")
    expect(src).toMatch(/downloadUif\(e\.id, periodKey\)/)
    expect(src).toMatch(/UIF worksheet/)
  })
})
