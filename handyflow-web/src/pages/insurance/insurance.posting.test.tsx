import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PremiumsTab from "./PremiumsTab"
import SettingsTab from "./SettingsTab"
import { postingLine, postingProblem, postingRequest, postingTone, spreadLine } from "./insurance.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a), delete: vi.fn() } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => true, usePermission: () => true }))
afterEach(() => { cleanup(); get.mockReset(); post.mockReset(); put.mockReset() })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("posting logic", () => {
  it("needs both accounts once on", () => {
    expect(postingProblem(false, "", "")).toBeNull()
    expect(postingProblem(true, "", "b")).toMatch(/expense/)
    expect(postingProblem(true, "e", "")).toMatch(/bank/)
    expect(postingProblem(true, "e", "b")).toBeNull()
    expect(postingRequest(true, "e", "b")).toEqual({ postToAccounts: true, expenseAccountId: "e", bankAccountId: "b", spreadPremiums: false, prepaidAccountId: null })
    expect(postingRequest(false, "", "")).toEqual({ postToAccounts: false, expenseAccountId: null, bankAccountId: null, spreadPremiums: false, prepaidAccountId: null })
  })
  it("needs the prepaid account to spread", () => {
    expect(postingProblem(true, "e", "b", true, "")).toMatch(/prepaid/)
    expect(postingProblem(false, "", "", true, "p")).toMatch(/switched on first/)
    expect(postingProblem(true, "e", "b", true, "p")).toBeNull()
    expect(postingRequest(true, "e", "b", true, "p")).toEqual({ postToAccounts: true, expenseAccountId: "e", bankAccountId: "b", spreadPremiums: true, prepaidAccountId: "p" })
    expect(postingRequest(true, "e", "b", false, "p").prepaidAccountId).toBeNull()
    expect(spreadLine(0, 0)).toBe(""); expect(spreadLine(12, 3)).toBe("Spread over 12 months, 3 moved to expense")
  })
  it("words the status", () => {
    expect(postingLine({ postingStatus: null, journalNumber: null, postingNote: null })).toBe("")
    expect(postingLine({ postingStatus: "POSTED", journalNumber: "JNL-7", postingNote: null })).toBe("In Accounts as JNL-7")
    expect(postingLine({ postingStatus: "FAILED", journalNumber: null, postingNote: "Period is locked" })).toBe("Period is locked")
    expect(postingTone("POSTED")).toBe("success"); expect(postingTone("FAILED")).toBe("danger"); expect(postingTone(null)).toBe("neutral")
  })
})

const paid = (over: object) => ({ id: "i1", policyId: "p1", policyNumber: "POL-1", insurerName: "Santam", lineOfBusiness: "MOTOR", dueDate: "2026-12-01", amount: 500, state: "PAID",
  paidOn: "2026-12-02", paidAmount: 500, reference: null, recordedName: "Sam", daysOverdue: 0, postingStatus: null, journalNumber: null, postingNote: null, spreadMonths: 0, releasedMonths: 0, apBillNumber: null, apBillStatus: null, ...over })

describe("PremiumsTab posting", () => {
  const answer = (rows: object[]) => async (url: string) => url.endsWith("/totals")
    ? { data: { data: { overdueCount: 0, overdueAmount: 0, dueSoonCount: 0, dueSoonAmount: 0, next30Count: 0, next30Amount: 0 } } } : { data: { data: rows } }
  it("shows where a paid premium stands in Accounts", async () => {
    get.mockImplementation(answer([paid({ postingStatus: "POSTED", journalNumber: "JNL-7" })]))
    wrap(<PremiumsTab />)
    expect(await screen.findByText(/In Accounts as JNL-7/)).toBeTruthy()
    expect(screen.queryByText("Post again")).toBeNull()
  })
  it("sends a due payment to Accounts Payable and shows the bill", async () => {
    get.mockImplementation(answer([paid({ state: "UPCOMING", paidOn: null, paidAmount: null }), paid({ id: "i2", state: "UPCOMING", paidOn: null, paidAmount: null, apBillNumber: "INS-P1-2027-01-15", apBillStatus: "Approved, to be paid" })]))
    post.mockResolvedValue({ data: {} })
    wrap(<PremiumsTab />)
    expect(await screen.findByText("Bill INS-P1-2027-01-15 · Approved, to be paid")).toBeTruthy()
    const buttons = screen.getAllByText("Send to Payables")
    expect(buttons.length).toBe(1)
    await userEvent.click(buttons[0])
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/premiums/i1/bill"))
  })
  it("shows how far a prepaid premium has been released", async () => {
    get.mockImplementation(answer([paid({ postingStatus: "POSTED", journalNumber: "JNL-7", spreadMonths: 12, releasedMonths: 3 })]))
    wrap(<PremiumsTab />)
    expect(await screen.findByText("Spread over 12 months, 3 moved to expense")).toBeTruthy()
  })
  it("offers to post again after a failure", async () => {
    get.mockImplementation(answer([paid({ postingStatus: "FAILED", postingNote: "Could not post to Accounts: period locked" })]))
    post.mockResolvedValue({ data: {} })
    wrap(<PremiumsTab />)
    expect(await screen.findByText(/period locked/)).toBeTruthy()
    await userEvent.click(screen.getByText("Post again"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/insurance/premiums/i1/post"))
  })
  it("shows nothing about Accounts when posting was never tried", async () => {
    get.mockImplementation(answer([paid({})]))
    wrap(<PremiumsTab />)
    await screen.findByText("POL-1")
    expect(screen.queryByText(/Accounts/)).toBeNull()
  })
})

describe("SettingsTab accounts", () => {
  const answer = async (url: string) => url.endsWith("/accounts")
    ? { data: { data: { current: { postToAccounts: false, expenseAccountId: null, bankAccountId: null, spreadPremiums: false, prepaidAccountId: null }, expenseAccounts: [{ id: "e1", code: "6100", name: "Insurance" }], bankAccounts: [{ id: "b1", name: "FNB Cheque" }], assetAccounts: [{ id: "a1", code: "1300", name: "Prepaid insurance" }] } } }
    : url.endsWith("/users") ? { data: { data: [] } } : { data: { data: { separateSettlement: false, settlementApprovalOver: null, approveCancel: false, approveLowerSum: false } } }
  it("will not save without both accounts, then saves", async () => {
    get.mockImplementation(answer); put.mockResolvedValue({ data: {} })
    wrap(<SettingsTab />)
    await userEvent.click(await screen.findByLabelText("Post premiums to Accounts"))
    await userEvent.click(screen.getAllByText("Save")[1])
    expect(await screen.findByText(/Choose the expense account/)).toBeTruthy()
    expect(put).not.toHaveBeenCalled()
    await userEvent.selectOptions(screen.getByLabelText("Expense account"), "e1")
    await userEvent.selectOptions(screen.getByLabelText("Bank account"), "b1")
    await userEvent.click(screen.getAllByText("Save")[1])
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/insurance/settings/accounts", { postToAccounts: true, expenseAccountId: "e1", bankAccountId: "b1", spreadPremiums: false, prepaidAccountId: null }))
  })
  it("spreads only with a prepaid account", async () => {
    get.mockImplementation(answer); put.mockResolvedValue({ data: {} })
    wrap(<SettingsTab />)
    await userEvent.click(await screen.findByLabelText("Post premiums to Accounts"))
    await userEvent.selectOptions(screen.getByLabelText("Expense account"), "e1")
    await userEvent.selectOptions(screen.getByLabelText("Bank account"), "b1")
    await userEvent.click(screen.getByLabelText("Spread premiums over the months"))
    await userEvent.click(screen.getAllByText("Save")[1])
    expect(await screen.findByText(/Choose the prepaid account/)).toBeTruthy()
    expect(put).not.toHaveBeenCalled()
    await userEvent.selectOptions(screen.getByLabelText("Prepaid account"), "a1")
    await userEvent.click(screen.getAllByText("Save")[1])
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/insurance/settings/accounts", { postToAccounts: true, expenseAccountId: "e1", bankAccountId: "b1", spreadPremiums: true, prepaidAccountId: "a1" }))
  })
})
