import { describe, it, expect } from "vitest"
import { rowActions, registerProblem, bankFormProblem, releasePeriodLabel } from "./selfServiceHelpers"
import type { AccessRow } from "../../types/payEmployeeAccess.types"

const row = (o: Partial<AccessRow> = {}): AccessRow => ({ employeeId: "e1", employeeName: "Thandi", hasIdNumber: true, email: "t@x.co.za", status: "NONE", ...o })

describe("rowActions", () => {
  it("offers an invite when email and ID are on file", () => {
    const a = rowActions(row())
    expect(a.canInvite).toBe(true); expect(a.inviteLabel).toBe("Invite"); expect(a.canRevoke).toBe(false)
  })
  it("says what is missing instead of inviting", () => {
    expect(rowActions(row({ email: null })).canInvite).toBe(false)
    expect(rowActions(row({ email: null })).problem).toContain("email")
    expect(rowActions(row({ hasIdNumber: false })).problem).toContain("ID or passport")
  })
  it("lets a waiting invite be sent again and switched off", () => {
    const a = rowActions(row({ status: "INVITED" }))
    expect(a.inviteLabel).toBe("Send again"); expect(a.canInvite).toBe(true); expect(a.canRevoke).toBe(true)
  })
  it("does not invite someone already signed up, but allows switching off", () => {
    const a = rowActions(row({ status: "ACTIVE" }))
    expect(a.canInvite).toBe(false); expect(a.canRevoke).toBe(true)
  })
})

describe("registerProblem", () => {
  it("checks the ID characters, length and match", () => {
    expect(registerProblem({ idLast4: "12", password: "longenough1", confirm: "longenough1" })).toContain("last 4")
    expect(registerProblem({ idLast4: "1234", password: "short", confirm: "short" })).toContain("at least")
    expect(registerProblem({ idLast4: "1234", password: "longenough1", confirm: "different11" })).toContain("match")
    expect(registerProblem({ idLast4: "1234", password: "longenough1", confirm: "longenough1" })).toBeNull()
  })
})

describe("bankFormProblem", () => {
  it("wants a bank, a 6 to 17 digit account and a 6 digit branch", () => {
    expect(bankFormProblem({ bankName: "", accountNumber: "1234567", branchCode: "250655" })).toContain("bank")
    expect(bankFormProblem({ bankName: "FNB", accountNumber: "12ab", branchCode: "250655" })).toContain("account")
    expect(bankFormProblem({ bankName: "FNB", accountNumber: "1234567", branchCode: "25" })).toContain("branch")
    expect(bankFormProblem({ bankName: "FNB", accountNumber: "1234567", branchCode: "250655" })).toBeNull()
  })
})

describe("releasePeriodLabel", () => {
  it("names the tax year as two years", () => {
    expect(releasePeriodLabel("ANNUAL", 2026)).toBe("Annual 2025/2026")
    expect(releasePeriodLabel("INTERIM", 2026)).toBe("Interim (first half) 2025/2026")
  })
})
