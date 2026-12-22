import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ParentalPoolPanel from "./ParentalPoolPanel"
import { canManagePools, canPutOnBalance, createProblem, daysProblem, poolLine, shareProblem, type Pool, type PoolView } from "./parentalPool.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn(), post: vi.fn() } }))

const pool: Pool = { id: "p1", label: "Dube family", totalDays: 100, allocatedDays: 60, leftDays: 40, status: "ACTIVE",
  members: [{ employeeId: "e1", employeeName: "Thandi Dube", employeeNumber: "E1", allocatedDays: 60, appliedDays: 20, toPutOnBalance: 40 }] }
const view: PoolView = { pools: [pool], note: "HR sets the pool of days for the family." }
const MANAGE = ["HR_MANAGE", "LEAVE_ADJUST"]

function wrap(perms: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><ParentalPoolPanel permissions={perms} /></QueryClientProvider>)
}
afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset(); vi.mocked(apiClient.post).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("parental-pools") ? { data: { data: view } } : { data: { data: [{ id: "e1", fullName: "Thandi Dube" }, { id: "e2", fullName: "Sipho Dube" }] } })
  vi.mocked(apiClient.put).mockResolvedValue({ data: {} }); vi.mocked(apiClient.post).mockResolvedValue({ data: {} })
})

describe("parental pool logic", () => {
  it("checks the same things the server does", () => {
    expect(daysProblem("")).not.toBeNull(); expect(daysProblem("-1")).not.toBeNull(); expect(daysProblem("abc")).not.toBeNull()
    expect(daysProblem("0")).toBeNull(); expect(daysProblem("365")).toBeNull(); expect(daysProblem("366")).not.toBeNull()
    expect(createProblem("Dube family", "100", "Agreed with both")).toBeNull()
    expect(createProblem("", "100", "Agreed with both")).not.toBeNull()
    expect(createProblem("child 0101015009087", "100", "Agreed with both")).toMatch(/ID numbers/)
    expect(createProblem("Dube", "0", "Agreed with both")).not.toBeNull()
    expect(createProblem("Dube", "100", "no")).toMatch(/reason/)
    expect(canManagePools(["HR_MANAGE"])).toBe(true); expect(canManagePools(["HR_READ"])).toBe(false)
    expect(canPutOnBalance(["HR_MANAGE"])).toBe(false); expect(canPutOnBalance(MANAGE)).toBe(true)
    expect(poolLine(pool)).toBe("100 days · 60 shared out · 40 left")
  })
  it("refuses a share over what is left, a third person, and one below what is on the balance", () => {
    expect(shareProblem(pool, "e2", "40", "Agreed with both")).toBeNull()
    expect(shareProblem(pool, "e2", "40.5", "Agreed with both")).toMatch(/Only 40 days/)
    expect(shareProblem(pool, "e1", "100", "Agreed with both")).toBeNull()
    expect(shareProblem(pool, "e1", "19", "Agreed with both")).toMatch(/already on this person's balance/)
    const two: Pool = { ...pool, members: [...pool.members, { ...pool.members[0], employeeId: "e2", allocatedDays: 0, appliedDays: 0, toPutOnBalance: 0 }] }
    expect(shareProblem(two, "e3", "1", "Agreed with both")).toMatch(/at most two/)
    expect(shareProblem(pool, "", "1", "Agreed with both")).toMatch(/Choose the employee/)
  })
})

describe("ParentalPoolPanel", () => {
  it("shows the pool, each share and what can be put on the balance", async () => {
    wrap(MANAGE)
    const card = await screen.findByLabelText("Pool Dube family")
    expect(card.textContent).toContain("100 days · 60 shared out · 40 left")
    expect(card.textContent).toContain("Thandi Dube: 60 days, 20 on the balance")
    expect(screen.getByText("Put 40 days on balance")).toBeTruthy()
  })
  it("hides the put-on-balance button without the leave adjustment right and the forms without HR manage", async () => {
    wrap(["HR_MANAGE"])
    await screen.findByLabelText("Pool Dube family")
    expect(screen.queryByText("Put 40 days on balance")).toBeNull()
    cleanup(); wrap(["HR_READ"])
    await screen.findByLabelText("Pool Dube family")
    expect(screen.queryByText("Start pool")).toBeNull()
  })
  it("puts days on the balance and starts a pool through the server", async () => {
    wrap(MANAGE)
    fireEvent.click(await screen.findByText("Put 40 days on balance"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/parental-pools/p1/shares/e1/put-on-balance", { reason: "Put on balance from the pool" }))
    fireEvent.change(screen.getByLabelText("Label (no child's name or ID)"), { target: { value: "Zulu family" } })
    fireEvent.change(screen.getByLabelText("Days for the family"), { target: { value: "50" } })
    fireEvent.change((document.getElementById("pp-why") as HTMLInputElement), { target: { value: "Agreed with both" } })
    fireEvent.click(screen.getByText("Start pool"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/parental-pools", { label: "Zulu family", totalDays: 50, reason: "Agreed with both" }))
  })
  it("shows nothing when it cannot be read or the answer is not a list of pools", async () => {
    vi.mocked(apiClient.get).mockRejectedValue(new Error("403"))
    const { container } = wrap(["HR_READ"])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(container.textContent).toBe("")
    cleanup(); vi.mocked(apiClient.get).mockResolvedValue({ data: { data: [] } })
    const second = wrap(["HR_READ"])
    await waitFor(() => expect(apiClient.get).toHaveBeenCalled())
    expect(second.container.textContent).toBe("")
  })
})
