import { describe, it, expect } from "vitest"
import { forClient, overpaidTotal, type OverpaidAccount } from "./overpayments.logic"

const a = (id: string, clientId: string, amt: number): OverpaidAccount => ({ id, clientId, debtorName: id, accountReference: null, overpaidAmount: amt })
describe("overpayments logic", () => {
  it("keeps only this client's accounts with an excess, largest first", () => {
    const rows = [a("x", "c1", 10), a("y", "c2", 99), a("z", "c1", 50), a("w", "c1", 0)]
    expect(forClient(rows, "c1").map(r => r.id)).toEqual(["z", "x"])
  })
  it("totals in whole cents", () => expect(overpaidTotal([a("x", "c", 0.1), a("y", "c", 0.2)])).toBe(0.3))
})
