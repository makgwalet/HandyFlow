// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyProfileTab from "./CollAgencyProfileTab"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const profile = { id: "p1", agencyName: "Acme Collections", firmRegistrationNumber: "F-1", firmRegistrationExpiryDate: "2027-03-01", defaultCommissionPct: 12.5, contactEmail: "a@acme.co", contactPhone: "0111234567", physicalAddress: "1 Main Rd" }
const mount = (data: any) => { api.get.mockResolvedValue({ data }); api.put.mockResolvedValue({ data: {} }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyProfileTab /></QueryClientProvider>) }

describe("CollAgencyProfileTab", () => {
  beforeEach(() => { api.get.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())

  it("fills the form from the saved profile", async () => {
    mount(profile)
    await waitFor(() => expect((screen.getByDisplayValue("Acme Collections") as HTMLInputElement).value).toBe("Acme Collections"))
    expect(screen.getByDisplayValue("12.5")).toBeTruthy()
  })
  it("starts with a 15% default when there is no profile yet, and cannot save without a name", async () => {
    mount(null)
    const save = (await screen.findByRole("button", { name: "Save profile" })) as HTMLButtonElement
    expect(screen.getByDisplayValue("15")).toBeTruthy()
    expect(save.disabled).toBe(true)
  })
  it("saves the edited profile", async () => {
    mount(profile)
    const name = (await screen.findByDisplayValue("Acme Collections")) as HTMLInputElement
    fireEvent.change(name, { target: { value: "Acme Recoveries" } })
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/collections-agency/profile", expect.objectContaining({ agencyName: "Acme Recoveries", defaultCommissionPct: 12.5 })))
    expect(await screen.findByText("Profile saved.")).toBeTruthy()
  })
  it("shows the server's message when saving fails", async () => {
    mount(profile); api.put.mockRejectedValueOnce({ response: { data: { message: "Commission must be between 0 and 100" } } })
    fireEvent.click(await screen.findByRole("button", { name: "Save profile" }))
    expect(await screen.findByText("Commission must be between 0 and 100")).toBeTruthy()
  })
})
