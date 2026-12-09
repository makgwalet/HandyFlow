// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import CollAgencyCollectorsTab from "./CollAgencyCollectorsTab"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "u1" } }) }))

const col = (o: any = {}) => ({ id: "c1", userId: null, fullName: "Amy Collector", registrationNumber: "R1", registrationExpiryDate: "2099-01-01", email: "amy@x.co", phone: null, active: true, ...o })
const mount = (rows: any[]) => { api.get.mockResolvedValue({ data: rows }); api.post.mockResolvedValue({ data: {} }); render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CollAgencyCollectorsTab /></QueryClientProvider>) }

describe("CollAgencyCollectorsTab", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("lists collectors", async () => { mount([col()]); expect(await screen.findByText("Amy Collector")).toBeTruthy(); expect(screen.getByText("1 registered collector")).toBeTruthy() })
  it("shows an expired registration", async () => { mount([col({ registrationExpiryDate: "2020-01-01" })]); expect(await screen.findByText(/REGISTRATION EXPIRED/)).toBeTruthy() })
  it("links an unlinked profile to the signed-in user", async () => {
    mount([col()])
    fireEvent.click(await screen.findByRole("button", { name: "Link to me" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/collectors/c1/link-me"))
  })
  it("shows who a profile is linked to and allows unlinking", async () => {
    mount([col({ userId: "u1" }), col({ id: "c2", fullName: "Ben", userId: "u9" })])
    expect(await screen.findByText(/Linked to you/)).toBeTruthy()
    expect(screen.getByText(/Linked to a user/)).toBeTruthy()
    fireEvent.click(screen.getAllByRole("button", { name: "Unlink user" })[0])
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/collections-agency/collectors/c1/unlink"))
  })
  it("shows the server's reason when linking is refused", async () => {
    mount([col()]); api.post.mockRejectedValueOnce({ response: { data: { message: "You are already linked to another collector profile. Unlink that one first." } } })
    fireEvent.click(await screen.findByRole("button", { name: "Link to me" }))
    expect(await screen.findByText(/already linked to another/)).toBeTruthy()
  })
})
