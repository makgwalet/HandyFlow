// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { TrialBalanceSection, LeadScheduleSection } from "./EngagementTrialBalance"
import { tbImportProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/trial-balances"
const snap = (o: any = {}) => ({ id: "t1", ref: "TB-001", label: "Final TB", kind: "CURRENT", periodEnd: "2026-02-28", lines: 2, totalDebit: 100, totalCredit: 100, difference: 0, ...o })

describe("trial balance helper", () => {
  it("needs a label, a date and the lines", () => {
    expect(tbImportProblem("", "2026-02-28", "x")).toMatch(/label/)
    expect(tbImportProblem("a", "", "x")).toMatch(/date/)
    expect(tbImportProblem("a", "2026-02-28", " ")).toMatch(/Paste/)
    expect(tbImportProblem("a", "2026-02-28", "x")).toBeNull()
  })
})

describe("TrialBalanceSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("imports a trial balance", async () => {
    api.get.mockImplementation(() => ok([]))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<TrialBalanceSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No trial balance imported yet.")
    expect((screen.getByText("Import trial balance") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Trial balance label"), { target: { value: "Final TB" } })
    fireEvent.change(screen.getByLabelText("Period end"), { target: { value: "2026-02-28" } })
    fireEvent.change(screen.getByLabelText("Trial balance lines"), { target: { value: "1000,Bank,100," } })
    fireEvent.click(screen.getByText("Import trial balance"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { label: "Final TB", kind: "CURRENT", periodEnd: "2026-02-28", sourceNote: null, text: "1000,Bank,100," }))
  })

  it("flags a trial balance that does not balance and shows its lines", async () => {
    api.get.mockImplementation((u: string) => ok(u.endsWith("/trial-balances") ? [snap({ difference: 40, totalDebit: 100, totalCredit: 60 })]
      : { snapshot: snap({ difference: 40, totalDebit: 100, totalCredit: 60 }), sourceNote: "Pastel export", lines: [{ accountCode: "1000", accountName: "Bank", debit: 100, credit: 0, balance: 100 }] }))
    wrap(<TrialBalanceSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText(/Does not balance: debits exceed credits by 40.00/)
    fireEvent.click(screen.getByText("View TB-001"))
    await screen.findByText("Source: Pastel export")
    expect(screen.getByText("Bank")).toBeTruthy()
  })

  it("hides the import on a closed engagement or without permission", async () => {
    api.get.mockImplementation(() => ok([]))
    wrap(<TrialBalanceSection id="e1" status="CLOSED" manage />)
    await screen.findByText("No trial balance imported yet.")
    expect(screen.queryByText("Import trial balance")).toBeNull()
    cleanup()
    wrap(<TrialBalanceSection id="e1" status="FIELDWORK" manage={false} />)
    await screen.findByText("No trial balance imported yet.")
    expect(screen.queryByText("Import trial balance")).toBeNull()
  })
})

describe("LeadScheduleSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("shows the lines with change and the accounts that are not mapped", async () => {
    api.get.mockImplementation(() => ok({ current: snap(), prior: snap({ id: "t0", ref: "TB-000", kind: "PRIOR", periodEnd: "2025-02-28" }),
      rows: [{ caption: "Cash", accounts: 2, inScopeAccounts: 1, current: 160, prior: 100, change: 60, changePercent: 60, withoutBalance: 1 }],
      unmapped: [{ code: "5000", name: "New account", current: 7, prior: null }] }))
    wrap(<LeadScheduleSection id="e1" />)
    await screen.findByText(/Cash \(1 account not in the trial balance\)/)
    expect(screen.getByText("60%")).toBeTruthy()
    expect(screen.getByText(/Accounts in the trial balance that are not in the account map \(1\)/)).toBeTruthy()
    expect(screen.getByText(/5000 · New account · Current 7.00 · Prior —/)).toBeTruthy()
  })

  it("explains what is needed when nothing is mapped", async () => {
    api.get.mockImplementation(() => ok({ current: null, prior: null, rows: [], unmapped: [] }))
    wrap(<LeadScheduleSection id="e1" />)
    await screen.findByText(/Map the accounts to statement lines first/)
  })
})
