// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, fireEvent, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AllocationTab from "./AllocationTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const perms = vi.hoisted(() => ({ admin: true, rule: {} as any }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perms.admin, usePermissions: () => perms.admin }))

const collector = (over: any = {}) => ({ userId: "u1", userName: "Thandi", tier: "SENIOR", team: "Legal", active: true, openCases: 4, maxOpenCases: 10, utilisationPercent: 40, portfolioValue: 25000, skills: ["hardship"], ...over })

function mount(admin = true, plan: any = { scope: "UNASSIGNED", assignments: [{ caseId: "c1", caseNumber: "DC-1", debtorName: "Acme", toUserName: "Thandi", ruleName: "Large debts" }], unallocated: [] }) {
  perms.admin = admin
  api.get.mockImplementation(async (url: string) => {
    if (url.endsWith("/settings")) return { data: { data: { enabled: false, defaultStrategy: "LEAST_LOADED", reallocateUnavailable: false } } }
    if (url.endsWith("/collectors")) return { data: { data: [collector()] } }
    if (url.endsWith("/rules")) return { data: { data: [{ id: "r1", name: "Large debts", ruleOrder: 10, active: true, minBalance: 50000, strategy: "LEAST_VALUE", ...perms.rule }] } }
    if (url.endsWith("/preview")) return { data: { data: plan } }
    if (url.includes("/identity/users")) return { data: { content: [{ id: "u2", firstName: "Sipho", lastName: "Dlamini" }] } }
    return { data: { data: [] } }
  })
  api.post.mockResolvedValue({ data: { data: { applied: 1, skipped: 0, failed: 0, problems: [] } } })
  api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AllocationTab /></QueryClientProvider>)
}

describe("AllocationTab", () => {
  beforeEach(() => { vi.clearAllMocks(); perms.rule = {} })
  afterEach(() => cleanup())

  it("shows the switch off by default, collectors with load and rules", async () => {
    mount()
    expect(await screen.findByText(/4 of 10 cases \(40%\)/)).toBeTruthy()
    expect((screen.getByLabelText(/Assign new and unassigned cases automatically/) as HTMLInputElement).checked).toBe(false)
    expect(await screen.findByText(/10\. Large debts/)).toBeTruthy()
  })

  it("turns automatic allocation on, keeping the other settings", async () => {
    mount()
    fireEvent.click(await screen.findByLabelText(/Assign new and unassigned cases automatically/))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/allocation/settings", { enabled: true, defaultStrategy: "LEAST_LOADED", reallocateUnavailable: false }))
  })

  it("is read-only without the admin permission", async () => {
    mount(false)
    await screen.findByText(/4 of 10 cases/)
    expect(screen.queryByText("Add or update a collector")).toBeNull()
    expect(screen.queryByText("New rule")).toBeNull()
    expect(screen.queryByText("Apply this plan")).toBeNull()
    expect((screen.getByLabelText(/Assign new and unassigned cases automatically/) as HTMLInputElement).disabled).toBe(true)
  })

  it("adds a collector from the user list", async () => {
    mount()
    fireEvent.click(await screen.findByText("Add or update a collector"))
    await screen.findByText("Sipho Dlamini")
    fireEvent.change(screen.getByLabelText("User"), { target: { value: "u2" } })
    fireEvent.change(screen.getByLabelText("Skills (comma separated)"), { target: { value: "Legal, legal, Hardship" } })
    fireEvent.click(screen.getByText("Save collector"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/allocation/collectors/u2",
      expect.objectContaining({ userName: "Sipho Dlamini", tier: "STANDARD", skills: ["legal", "hardship"], maxOpenCases: null })))
  })

  it("only allows applying after a preview with something to do", async () => {
    mount()
    await screen.findByText(/4 of 10 cases/)
    const apply = screen.getByText("Apply this plan") as HTMLButtonElement
    expect(apply.disabled).toBe(true)
    fireEvent.click(screen.getByText("Preview (changes nothing)"))
    expect(await screen.findByText(/1 case would be assigned/)).toBeTruthy()
    expect(screen.getByText(/DC-1/)).toBeTruthy()
    expect((screen.getByText("Apply this plan") as HTMLButtonElement).disabled).toBe(false)
    fireEvent.change(screen.getByLabelText("Which cases"), { target: { value: "UNAVAILABLE" } })
    expect((screen.getByText("Apply this plan") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Which cases"), { target: { value: "UNASSIGNED" } })
    fireEvent.click(screen.getByText("Preview (changes nothing)"))
    await screen.findByText(/1 case would be assigned/)
    fireEvent.click(screen.getByText("Apply this plan"))
    expect(await screen.findByText(/1 assigned, 0 skipped, 0 failed/)).toBeTruthy()
    expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/allocation/apply", { scope: "UNASSIGNED", fromUserId: null })
  })

  it("needs a collector chosen when moving cases off someone", async () => {
    mount()
    await screen.findByText(/4 of 10 cases/)
    fireEvent.change(screen.getByLabelText("Which cases"), { target: { value: "FROM_USER" } })
    expect(screen.getByText(/Choose which collector/)).toBeTruthy()
    expect((screen.getByText("Preview (changes nothing)") as HTMLButtonElement).disabled).toBe(true)
  })

  it("creates a rule and shows server errors", async () => {
    mount()
    fireEvent.click(await screen.findByText("New rule"))
    fireEvent.change(screen.getByLabelText("Rule name"), { target: { value: "Old small debts" } })
    fireEvent.change(screen.getByLabelText("Oldest (days)"), { target: { value: "120" } })
    api.post.mockRejectedValueOnce({ response: { data: { message: "A rule with that order already exists" } } })
    fireEvent.click(screen.getByText("Save rule"))
    expect(await screen.findByText("A rule with that order already exists")).toBeTruthy()
    expect(api.post).toHaveBeenCalledWith("/api/v1/debtcollection/allocation/rules", expect.objectContaining({ name: "Old small debts", ruleOrder: 10, maxAgeDays: 120, minBalance: null, statuses: [] }))
  })
  it("edits a rule and keeps the statuses it already had", async () => {
    perms.rule = { statuses: ["OPEN", "DEMAND_SENT"], maxBalance: 90000 }
    mount()
    fireEvent.click(await screen.findByRole("button", { name: "Edit" }))
    expect((screen.getByLabelText("Rule name") as HTMLInputElement).value).toBe("Large debts")
    expect((screen.getByLabelText("Largest balance (R)") as HTMLInputElement).value).toBe("90000")
    fireEvent.change(screen.getByLabelText("Order"), { target: { value: "20" } })
    fireEvent.click(screen.getByText("Save changes"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/allocation/rules/r1", expect.objectContaining({ name: "Large debts", ruleOrder: 20, minBalance: 50000, maxBalance: 90000, statuses: ["OPEN", "DEMAND_SENT"] })))
    expect(api.post).not.toHaveBeenCalledWith("/api/v1/debtcollection/allocation/rules", expect.anything())
  })
  it("offers no Edit button without the admin permission", async () => {
    mount(false)
    await screen.findByText(/Large debts/)
    expect(screen.queryByRole("button", { name: "Edit" })).toBeNull()
  })
})
