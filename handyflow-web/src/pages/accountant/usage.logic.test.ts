import { describe, it, expect } from "vitest"
import { monthLabel, bytesText, changeText } from "./usage.logic"

describe("usage helpers", () => {
  it("labels months", () => {
    expect(monthLabel("2026-11")).toBe("Nov 2026")
    expect(monthLabel("2026-13")).toBe("2026-13")
    expect(monthLabel("")).toBe("")
  })
  it("writes bytes in decimal units", () => {
    expect(bytesText(0)).toBe("0 B")
    expect(bytesText(999)).toBe("999 B")
    expect(bytesText(12_400_000)).toBe("12.4 MB")
    expect(bytesText(3_200_000_000)).toBe("3.20 GB")
    expect(bytesText(undefined)).toBe("0 B")
  })
  it("describes change", () => {
    expect(changeText(5, undefined)).toBe("")
    expect(changeText(5, 5)).toBe("no change")
    expect(changeText(7, 5)).toBe("up 2")
    expect(changeText(3, 5)).toBe("down 2")
  })
})
