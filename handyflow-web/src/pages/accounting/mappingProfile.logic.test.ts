import { describe, expect, it } from "vitest"
import { headerSignature, loadProfile, saveProfile, type KeyValueStorage } from "./mappingProfile.logic"
import type { Mapping } from "./statementImport.logic"

const memory = (): KeyValueStorage & { data: Map<string, string> } => {
  const data = new Map<string, string>()
  return { data, getItem: k => data.get(k) ?? null, setItem: (k, v) => { data.set(k, v) } }
}
const headers = ["Posting Date", "Details", "Debit", "Credit", "Balance"]
const mapping: Mapping = { date: 0, description: 1, reference: -1, amount: -1, debit: 2, credit: 3, balance: 4 }

describe("mapping profiles", () => {
  it("round-trips for the same bank account and headers", () => {
    const s = memory()
    saveProfile(s, "b1", headers, mapping)
    expect(loadProfile(s, "b1", headers)).toEqual(mapping)
  })
  it("ignores header case and spacing", () => {
    const s = memory()
    saveProfile(s, "b1", headers, mapping)
    expect(loadProfile(s, "b1", [" posting date", "DETAILS", "debit ", "Credit", "balance"])).toEqual(mapping)
    expect(headerSignature([" A ", "b"])).toBe("a|b")
  })
  it("is not used for another bank account or other headers", () => {
    const s = memory()
    saveProfile(s, "b1", headers, mapping)
    expect(loadProfile(s, "b2", headers)).toBeNull()
    expect(loadProfile(s, "b1", ["Date", "Narrative", "Amount"])).toBeNull()
  })
  it("will not save a mapping that cannot be used", () => {
    const s = memory()
    saveProfile(s, "b1", headers, { ...mapping, date: -1 })
    expect(s.data.size).toBe(0)
  })
  it("refuses a stored mapping that points past the headers, or is damaged", () => {
    const s = memory()
    s.setItem(`acc-import-profile:b1:${headerSignature(headers)}`, JSON.stringify({ ...mapping, balance: 9 }))
    expect(loadProfile(s, "b1", headers)).toBeNull()
    s.setItem(`acc-import-profile:b1:${headerSignature(headers)}`, "{not json")
    expect(loadProfile(s, "b1", headers)).toBeNull()
    s.setItem(`acc-import-profile:b1:${headerSignature(headers)}`, JSON.stringify({ date: "0" }))
    expect(loadProfile(s, "b1", headers)).toBeNull()
  })
  it("a storage that throws means nothing is remembered, not a failure", () => {
    const bad: KeyValueStorage = { getItem: () => { throw new Error("blocked") }, setItem: () => { throw new Error("full") } }
    expect(() => saveProfile(bad, "b1", headers, mapping)).not.toThrow()
    expect(loadProfile(bad, "b1", headers)).toBeNull()
    expect(loadProfile(null, "b1", headers)).toBeNull()
  })
})
