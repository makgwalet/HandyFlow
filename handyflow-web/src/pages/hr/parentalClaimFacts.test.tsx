import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ParentalClaimFactsPanel from "./ParentalClaimFactsPanel"
import { canDownloadClaimFacts, claimFactsUrl, monthsProblem } from "./parentalClaimFacts.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn() } }))
const ALL = ["HR_SENSITIVE_READ", "HR_MANAGE", "PAYROLL_READ"]

function wrap(perms: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><ParentalClaimFactsPanel permissions={perms} /></QueryClientProvider>)
}
afterEach(() => cleanup())
beforeEach(() => {
  vi.mocked(apiClient.get).mockReset()
  vi.mocked(apiClient.get).mockImplementation(async (url: string) => url.includes("employees?") ? { data: { data: [{ id: "e1", fullName: "Thandi Dube" }] } } : { data: "csv" })
  ;(URL as any).createObjectURL = vi.fn(() => "blob:x"); (URL as any).revokeObjectURL = vi.fn()
})

describe("claim facts logic", () => {
  it("needs sensitive read, HR manage and a payroll read right", () => {
    expect(canDownloadClaimFacts(ALL)).toBe(true)
    expect(canDownloadClaimFacts(["HR_SENSITIVE_READ", "HR_MANAGE", "PAYROLL_RUN"])).toBe(true)
    expect(canDownloadClaimFacts(["HR_MANAGE", "PAYROLL_READ"])).toBe(false)
    expect(canDownloadClaimFacts(["HR_SENSITIVE_READ", "PAYROLL_READ"])).toBe(false)
    expect(canDownloadClaimFacts(["HR_SENSITIVE_READ", "HR_MANAGE"])).toBe(false)
  })
  it("months are whole numbers from 1 to 24", () => {
    for (const bad of ["", "0", "25", "1.5", "abc"]) expect(monthsProblem(bad)).not.toBeNull()
    for (const ok of ["1", "12", "24", " 6 "]) expect(monthsProblem(ok)).toBeNull()
    expect(claimFactsUrl("e 1", " 12 ")).toBe("/api/v1/hr/parental-claim-facts/e%201/file.csv?months=12")
  })
})

describe("ParentalClaimFactsPanel", () => {
  it("shows nothing without the rights and does not even ask for the employee list", async () => {
    const { container } = wrap(["HR_MANAGE"])
    expect(container.textContent).toBe("")
    expect(apiClient.get).not.toHaveBeenCalled()
  })
  it("asks for the file for the chosen person and months", async () => {
    wrap(ALL)
    await screen.findByText("Thandi Dube")
    const btn = screen.getByText("Download facts (with ID number)") as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Months of payslips"), { target: { value: "6" } })
    fireEvent.click(btn)
    await waitFor(() => expect(apiClient.get).toHaveBeenCalledWith("/api/v1/hr/parental-claim-facts/e1/file.csv?months=6", { responseType: "blob" }))
  })
  it("blocks a bad month count and says when the download fails", async () => {
    wrap(ALL)
    await screen.findByText("Thandi Dube")
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Months of payslips"), { target: { value: "30" } })
    expect(screen.getByText(/between 1 and 24/)).toBeTruthy()
    expect((screen.getByText("Download facts (with ID number)") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Months of payslips"), { target: { value: "12" } })
    vi.mocked(apiClient.get).mockRejectedValueOnce(new Error("500"))
    fireEvent.click(screen.getByText("Download facts (with ID number)"))
    expect((await screen.findByRole("alert")).textContent).toContain("could not be downloaded")
  })
})
