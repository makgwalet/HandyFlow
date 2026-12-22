import { afterEach, describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PayrollJournalPanel from "./PayrollJournalPanel"
import PayRunJournalPanel from "./PayRunJournalPanel"
import { FIELDS, canPostJournal, canSetJournal, codesOf, journalBody, journalSettingsProblem } from "./payrollJournal.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn(), post: vi.fn() } }))

const none = { salaries: null, employerCost: null, paye: null, uif: null, sdl: null, netPay: null, deductions: null, eti: null }
const full = { ...none, salaries: "5110", employerCost: "5111", paye: "2200", uif: "2210", sdl: "2220", netPay: "2300" }

const qc = () => new QueryClient({ defaultOptions: { queries: { retry: false } } })
afterEach(() => cleanup())
beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset(); vi.mocked(apiClient.post).mockReset() })

describe("payroll journal logic", () => {
  it("needs the main accounts to switch on, but not deductions or ETI", () => {
    const c = codesOf(full)
    expect(journalSettingsProblem(c, true, "set up for 2027")).toBeNull()
    expect(journalSettingsProblem({ ...c, sdl: "" }, true, "set up for 2027")).toMatch(/SDL payable/)
    expect(journalSettingsProblem({ ...c, sdl: "" }, false, "turning it off")).toBeNull()
  })
  it("refuses long codes or codes with spaces, and a missing reason", () => {
    const c = codesOf(full)
    expect(journalSettingsProblem({ ...c, paye: "22 00" }, true, "set up for 2027")).not.toBeNull()
    expect(journalSettingsProblem({ ...c, paye: "x".repeat(21) }, true, "set up for 2027")).not.toBeNull()
    expect(journalSettingsProblem(c, true, "no")).not.toBeNull()
  })
  it("sends blanks as null and trims", () => {
    const body = journalBody({ ...codesOf(none), salaries: " 5110 " }, false, " why now ")
    expect(body.codes.salaries).toBe("5110"); expect(body.codes.paye).toBeNull(); expect(body.reason).toBe("why now"); expect(body.enabled).toBe(false)
  })
  it("has a field for every account line", () => { expect(FIELDS.map(f => f.key).sort()).toEqual(Object.keys(none).sort()) })
  it("rights: configure to set up, finalise to post", () => {
    expect(canSetJournal(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true); expect(canSetJournal(["PAYROLL_FINALISE"])).toBe(false)
    expect(canPostJournal(["PAYROLL_FINALISE"])).toBe(true); expect(canPostJournal(["PAYROLL_READ"])).toBe(false)
  })
})

describe("company set-up panel", () => {
  it("starts off with nothing chosen and saves the chosen accounts with a reason", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { enabled: false, codes: none, note: "n" } } })
    vi.mocked(apiClient.put).mockResolvedValue({ data: { data: { enabled: true, codes: full } } })
    render(<QueryClientProvider client={qc()}><PayrollJournalPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} /></QueryClientProvider>)
    await screen.findByText(/Off: nothing is posted/)
    expect((screen.getByLabelText("Allow posting pay runs to Accounting") as HTMLInputElement).checked).toBe(false)
    fireEvent.click(screen.getByLabelText("Allow posting pay runs to Accounting"))
    const set = (label: string, v: string) => fireEvent.change(screen.getByLabelText(label), { target: { value: v } })
    set("Salaries and wages (expense)", "5110"); set("Employer UIF and SDL (expense)", "5111"); set("PAYE payable", "2200")
    set("UIF payable", "2210"); set("SDL payable", "2220"); set("Net pay owed to employees", "2300")
    fireEvent.change(screen.getByLabelText("Reason for the change"), { target: { value: "agreed with accountant" } })
    fireEvent.click(screen.getByLabelText("Save payroll journal settings"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/accounting/settings", expect.objectContaining({ enabled: true, reason: "agreed with accountant", codes: expect.objectContaining({ salaries: "5110", deductions: null }) })))
  })
  it("cannot switch on until the accounts are chosen", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { enabled: false, codes: none } } })
    render(<QueryClientProvider client={qc()}><PayrollJournalPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} /></QueryClientProvider>)
    await screen.findByText(/Off: nothing is posted/)
    fireEvent.click(screen.getByLabelText("Allow posting pay runs to Accounting"))
    fireEvent.change(screen.getByLabelText("Reason for the change"), { target: { value: "agreed with accountant" } })
    expect((screen.getByLabelText("Save payroll journal settings") as HTMLButtonElement).disabled).toBe(true)
  })
  it("shows no editing without the right", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { enabled: false, codes: none } } })
    render(<QueryClientProvider client={qc()}><PayrollJournalPanel permissions={["PAYROLL_READ"]} /></QueryClientProvider>)
    await screen.findByText(/Only a payroll configuration administrator/)
    expect(screen.queryByLabelText("Save payroll journal settings")).toBeNull()
  })
})

const preview = (over: object) => ({ payRunId: "r1", payRunNumber: "PR-1", payRunStatus: "FINALISED", enabled: true, posted: false, entryNumber: null, postedAt: null, lines: [], total: null, problem: null, ...over })

describe("pay run panel", () => {
  it("shows nothing when posting is off", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: preview({ enabled: false, problem: "off" }) } })
    render(<QueryClientProvider client={qc()}><PayRunJournalPanel runId="r1" permissions={["PAYROLL_FINALISE"]} /></QueryClientProvider>)
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(screen.queryByLabelText("Post to Accounting")).toBeNull()
  })
  it("shows the lines and posts once on the button", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: preview({ lines: [{ label: "Salaries and wages", accountCode: "5110", debit: 1000, credit: 0 }, { label: "Net pay owed to employees", accountCode: "2300", debit: 0, credit: 1000 }], total: 1000 }) } })
    vi.mocked(apiClient.post).mockResolvedValue({ data: { data: preview({ posted: true, entryNumber: "JE-9" }) } })
    render(<QueryClientProvider client={qc()}><PayRunJournalPanel runId="r1" permissions={["PAYROLL_FINALISE"]} /></QueryClientProvider>)
    await screen.findByText("Salaries and wages")
    fireEvent.click(screen.getByRole("button", { name: "Post to Accounting" }))
    await screen.findByText(/Posted to Accounting as JE-9/)
    expect(apiClient.post).toHaveBeenCalledTimes(1)
  })
  it("gives no button to someone who may not finalise, and explains a problem", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: preview({ lines: [{ label: "Salaries and wages", accountCode: "5110", debit: 5, credit: 0 }], total: 5 }) } })
    render(<QueryClientProvider client={qc()}><PayRunJournalPanel runId="r1" permissions={["PAYROLL_READ"]} /></QueryClientProvider>)
    await screen.findByText(/Only someone who may finalise/)
    expect(screen.queryByRole("button", { name: "Post to Accounting" })).toBeNull()
    cleanup()
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: preview({ problem: "Choose an account for: SDL payable." }) } })
    render(<QueryClientProvider client={qc()}><PayRunJournalPanel runId="r1" permissions={["PAYROLL_FINALISE"]} /></QueryClientProvider>)
    await screen.findByText("Choose an account for: SDL payable.")
  })
})
