import { describe, expect, it } from "vitest"
import { MAX_DAYS, packFileName, periodProblem, shortHash, verificationText } from "./auditPack.logic"

describe("audit pack logic", () => {
  it("checks the period like the server does", () => {
    expect(periodProblem("", "2026-02-01")).toBe("Choose the period to audit")
    expect(periodProblem("2026-03-01", "2026-02-01")).toContain("on or after")
    expect(periodProblem("2025-03-01", "2026-02-28")).toBeNull()
    expect(periodProblem("2024-01-01", "2024-01-01")).toBeNull()
  })
  it("allows exactly 731 days and refuses 732", () => {
    expect(MAX_DAYS).toBe(731)
    expect(periodProblem("2024-01-01", "2026-01-01")).toBeNull()      // 731 days
    expect(periodProblem("2024-01-01", "2026-01-02")).toBe("A pack covers at most two years")
  })
  it("names the file after the period", () => { expect(packFileName("2025-03-01", "2026-02-28")).toBe("audit-pack-2025-03-01-to-2026-02-28.zip") })
  it("shortens a hash for display", () => {
    expect(shortHash("abcdef0123456789abcdef0123456789")).toBe("abcdef01…23456789")
    expect(shortHash("abc")).toBe("abc")
  })
  it("explains a verification", () => {
    expect(verificationText({ matches: true, storedSha256: "a", currentSha256: "a", changedFiles: [] })).toContain("exactly the same")
    expect(verificationText({ matches: false, storedSha256: "a", currentSha256: "b", changedFiles: ["trial-balance.csv"] })).toBe("The books have changed since this pack was made. Changed: trial-balance.csv.")
  })
})
