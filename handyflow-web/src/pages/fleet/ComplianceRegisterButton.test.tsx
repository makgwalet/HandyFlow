import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ComplianceTab from "./ComplianceTab"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })

beforeEach(() => { get.mockReset(); get.mockImplementation(() => ok({ content: [], totalElements: 0, totalPages: 0 })); URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn() })
afterEach(cleanup)

describe("compliance register button", () => {
  it("asks the server for the register PDF", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ComplianceTab /></QueryClientProvider>)
    fireEvent.click(await screen.findByText("Register PDF"))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/fleet/compliance-register.pdf", { responseType: "blob" }))
  })
})
