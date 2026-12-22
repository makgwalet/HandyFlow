import { afterEach, describe, expect, it, vi, beforeEach } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import LeaveEntitlementPanel from "./LeaveEntitlementPanel"
import { canSetEntitlement, companyBody, figuresOf, figuresProblem, personBody, summaryLine, unchangedFigures } from "./leaveEntitlement.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn() } }))

const view = {
  company: { annualDays: null, sickDays: null, familyDays: null, countBySchedule: false },
  people: [{ employeeId: "e1", employeeName: "Thandi Zulu", annualDays: 21, sickDays: 36, familyDays: null, inForceAnnual: 21, inForceSick: 36, inForceFamily: 3 }],
}

function wrap(perms: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><LeaveEntitlementPanel permissions={perms} /></QueryClientProvider>)
}

afterEach(() => cleanup())

beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) =>
    url.includes("leave-entitlements") ? { data: { data: view } } : { data: { data: [{ id: "e1", fullName: "Thandi Zulu" }] } })
  vi.mocked(apiClient.put).mockResolvedValue({ data: { data: view } })
})

describe("leave entitlement logic", () => {
  it("blank is allowed and means the standard; bad figures are explained", () => {
    const blank = { annualDays: "", sickDays: "", familyDays: "" }
    expect(figuresProblem(blank, "Contract says so")).toBeNull()
    expect(figuresProblem({ ...blank, annualDays: "0" }, "Contract says so")).toMatch(/more than zero/)
    expect(figuresProblem({ ...blank, annualDays: "61" }, "Contract says so")).toMatch(/more than 60/)
    expect(figuresProblem({ ...blank, sickDays: "181" }, "Contract says so")).toMatch(/180/)
    expect(figuresProblem({ ...blank, familyDays: "1.234" }, "Contract says so")).toMatch(/two decimals/)
    expect(figuresProblem({ ...blank, annualDays: "21" }, "no")).toMatch(/reason/)
  })
  it("sends blanks as null and numbers as numbers", () => {
    expect(companyBody({ annualDays: "21", sickDays: "", familyDays: "5" }, true, " why now ")).toEqual({ annualDays: 21, sickDays: null, familyDays: 5, countBySchedule: true, reason: "why now" })
    expect(personBody({ annualDays: "", sickDays: "", familyDays: "" }, "reset it")).toEqual({ annualDays: null, sickDays: null, familyDays: null, reason: "reset it" })
  })
  it("describes the company's position and who may change it", () => {
    expect(summaryLine(view.company)).toMatch(/Annual 15 \(standard\)/)
    expect(summaryLine(view.company)).toMatch(/Monday to Friday/)
    expect(summaryLine({ ...view.company, annualDays: 18, countBySchedule: true })).toMatch(/Annual 18, .*follow each person's work schedule/)
    expect(canSetEntitlement(["HR_MANAGE"])).toBe(true)
    expect(canSetEntitlement(["HR_READ"])).toBe(false)
    expect(unchangedFigures(figuresOf(view.company), { annualDays: " ", sickDays: "", familyDays: "" })).toBe(true)
  })
})

describe("LeaveEntitlementPanel", () => {
  it("is read-only without HR_MANAGE", async () => {
    wrap(["HR_READ"])
    expect(await screen.findByText(/Only an HR manager can change these/)).toBeTruthy()
    expect(screen.queryByLabelText("Save company leave days")).toBeNull()
    expect(screen.getByText("Thandi Zulu")).toBeTruthy()
  })
  it("saves the company's figures with a reason and the switch", async () => {
    wrap(["HR_MANAGE"])
    const save = await screen.findByLabelText("Save company leave days") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Annual days a year", { selector: "#lec-annualDays" }), { target: { value: "18" } })
    fireEvent.click(screen.getByLabelText("Count leave days from each person's work schedule"))
    fireEvent.change(screen.getByLabelText("Reason for the change", { selector: "#lec-why" }), { target: { value: "Policy from March" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/leave-entitlements/company",
      { annualDays: 18, sickDays: null, familyDays: null, countBySchedule: true, reason: "Policy from March" }))
  })
  it("saves one person's own figures", async () => {
    wrap(["HR_MANAGE"])
    await screen.findByLabelText("Save this person's leave days")
    await waitFor(() => expect(screen.getAllByRole("option").length).toBeGreaterThan(1))
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    expect((screen.getByLabelText("Annual days a year", { selector: "#lep-annualDays" }) as HTMLInputElement).value).toBe("21")
    fireEvent.change(screen.getByLabelText("Annual days a year", { selector: "#lep-annualDays" }), { target: { value: "22" } })
    fireEvent.change(screen.getByLabelText("Reason for the change", { selector: "#lep-why" }), { target: { value: "New contract" } })
    fireEvent.click(screen.getByLabelText("Save this person's leave days"))
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/leave-entitlements/employees/e1",
      { annualDays: 22, sickDays: 36, familyDays: null, reason: "New contract" }))
  })
  it("shows nothing when the figures cannot be read", async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    const { container } = wrap(["HR_MANAGE"])
    await waitFor(() => expect(container.querySelector("section")).toBeNull())
  })
})
