// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FeeRulesTab from "./FeeRulesTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))

const rule = (over: any = {}) => ({
  id: "r1", code: "LETTER_FEE", ruleVersion: 1, description: "Letter of demand", calcMethod: "FIXED", fixedAmount: 150,
  effectiveFrom: "2026-12-01", legalBasisNote: "Agreement clause 9", status: "DRAFT", ...over,
})

function mount(list: any[], admin = true) {
  perms.admin = admin
  api.get.mockResolvedValue({ data: { data: list } })
  api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><FeeRulesTab /></QueryClientProvider>)
}

describe("FeeRulesTab", () => {
  beforeEach(() => vi.clearAllMocks())
  afterEach(() => cleanup())

  it("lists rules with status and basis", async () => {
    mount([rule(), rule({ id: "r2", code: "SMS_FEE", status: "APPROVED", calcMethod: "PERCENT_OF_OUTSTANDING", percentOfOutstanding: 5, fixedAmount: null, approvedByName: "Sipho" })])
    expect(await screen.findByText(/Draft, not usable yet/)).toBeTruthy()
    expect(screen.getByText(/5% of the amount outstanding/)).toBeTruthy()
    expect(screen.getByText(/Approved by Sipho/)).toBeTruthy()
    expect(screen.getAllByText(/Basis:/).length).toBe(2)
  })

  it("says no fee can be charged when there are no rules", async () => {
    mount([])
    expect(await screen.findByText(/No fee can be charged until one is approved/)).toBeTruthy()
  })

  it("hides actions without the admin permission", async () => {
    mount([rule()], false)
    await screen.findByText("LETTER_FEE")
    expect(screen.queryByText("New fee rule")).toBeNull()
    expect(screen.queryByText("Approve")).toBeNull()
  })

  it("drafts a rule only when complete, with the legal basis", async () => {
    mount([])
    fireEvent.click(await screen.findByText("New fee rule"))
    expect((screen.getByText("Save as draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Code"), { target: { value: "letter_fee" } })
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "Letter of demand" } })
    fireEvent.change(screen.getByLabelText("Amount (R)"), { target: { value: "150" } })
    fireEvent.change(screen.getByLabelText("Takes effect"), { target: { value: "2026-12-01" } })
    expect(screen.getByText(/Say why this fee is lawful/)).toBeTruthy()
    expect((screen.getByText("Save as draft") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why this fee is lawful"), { target: { value: "Clause 9" } })
    fireEvent.click(screen.getByText("Save as draft"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/fee-rules", expect.objectContaining({
      code: "LETTER_FEE", calcMethod: "FIXED", fixedAmount: 150, percentOfOutstanding: null, maxPerCase: null, legalBasisNote: "Clause 9" })))
  })

  it("approves a draft and shows the four-eyes refusal from the server", async () => {
    mount([rule()])
    api.post.mockRejectedValue({ response: { data: { message: "The author cannot approve their own rule" } } })
    fireEvent.click(await screen.findByText("Approve"))
    expect(await screen.findByText("The author cannot approve their own rule")).toBeTruthy()
  })

  it("retires an approved rule with a reason", async () => {
    mount([rule({ status: "APPROVED" })])
    fireEvent.click(await screen.findByText("Retire"))
    expect((screen.getByText("Confirm retire") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason for retiring"), { target: { value: "Replaced by tariff" } })
    fireEvent.click(screen.getByText("Confirm retire"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/fee-rules/r1/retire", { reason: "Replaced by tariff" }))
  })
})
