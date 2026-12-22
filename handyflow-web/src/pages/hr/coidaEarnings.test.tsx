import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import CoidaEarningsPanel from "./CoidaEarningsPanel"
import { canSeeCoida, coidaCsvUrl, coidaFile, coidaProblem, coidaUrl, type CoidaWorksheet } from "./coidaEarnings.logic"
import { apiClient } from "../../api/client"

let perms: string[] = ["PAYROLL_STATUTORY_EXPORT"]
vi.mock("../../hooks/useAuth", () => ({ useAuth: () => ({ user: { permissions: perms } }) }))
vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))

const sheet: CoidaWorksheet = { endYear: 2027, from: "2026-03-01", to: "2027-02-28", maximum: 500000, people: 2, overMaximum: 1, totalPaid: 800000, totalCounted: 600000, averageEmployees: 2,
  notes: ["A worksheet from the finalised pay runs."], lines: [
    { employeeNumber: "E1", name: "A One", earnings: 700000, counted: 500000, overMaximum: true, check: null },
    { employeeNumber: "E2", name: "B Two", earnings: 100000, counted: 100000, overMaximum: false, check: "No ID number or passport on record" }] }

afterEach(() => cleanup())
beforeEach(() => { perms = ["PAYROLL_STATUTORY_EXPORT"]; vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.get).mockResolvedValue({ data: { data: sheet } }) })

describe("coida logic", () => {
  it("builds urls and checks the inputs", () => {
    expect(coidaUrl(2027, " 500000 ")).toBe("/api/v1/hr/coida/earnings?year=2027&maximum=500000")
    expect(coidaCsvUrl(2027, "500000")).toContain("earnings.csv")
    expect(coidaFile(2027)).toBe("COIDA-earnings-2026-03-to-2027-02.csv")
    expect(coidaProblem(2027, "500000")).toBeNull()
    expect(coidaProblem(2027, "")).not.toBeNull(); expect(coidaProblem(2027, "0")).not.toBeNull(); expect(coidaProblem(2027, "abc")).not.toBeNull()
    expect(coidaProblem(2027, "100000001")).not.toBeNull(); expect(coidaProblem(1999, "5")).not.toBeNull()
    expect(canSeeCoida(["PAYROLL_STATUTORY_EXPORT"])).toBe(true); expect(canSeeCoida(["PAYROLL_READ"])).toBe(false)
  })
})

describe("CoidaEarningsPanel", () => {
  it("shows nothing without the export right", () => {
    perms = ["PAYROLL_READ"]
    const { container } = render(<CoidaEarningsPanel />)
    expect(container.textContent).toBe("")
  })
  it("has no maximum filled in and does not ask until one is entered", () => {
    render(<CoidaEarningsPanel />)
    expect((screen.getByLabelText("Maximum earnings per person (R)") as HTMLInputElement).value).toBe("")
    expect((screen.getByText("Show earnings") as HTMLButtonElement).disabled).toBe(true)
    expect(apiClient.get).not.toHaveBeenCalled()
  })
  it("shows the worksheet, its checks and notes", async () => {
    render(<CoidaEarningsPanel />)
    fireEvent.change(screen.getByLabelText("Period ends in February of"), { target: { value: "2027" } })
    fireEvent.change(screen.getByLabelText("Maximum earnings per person (R)"), { target: { value: "500000" } })
    fireEvent.click(screen.getByText("Show earnings"))
    const region = await screen.findByLabelText("Earnings worksheet")
    expect(region.textContent).toContain("held to the maximum"); expect(region.textContent).toContain("No ID number or passport on record")
    expect(region.textContent).toContain("1 over the maximum")
    expect(vi.mocked(apiClient.get).mock.calls[0][0]).toBe("/api/v1/hr/coida/earnings?year=2027&maximum=500000")
    expect(screen.getByText(/Download as spreadsheet/)).toBeTruthy()
  })
  it("explains a refusal", async () => {
    vi.mocked(apiClient.get).mockRejectedValue({ response: { data: { message: "Enter the maximum earnings." } } })
    render(<CoidaEarningsPanel />)
    fireEvent.change(screen.getByLabelText("Maximum earnings per person (R)"), { target: { value: "500000" } })
    fireEvent.click(screen.getByText("Show earnings"))
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("Enter the maximum"))
  })
})
