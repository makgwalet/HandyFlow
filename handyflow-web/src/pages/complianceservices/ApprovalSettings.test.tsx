// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ApprovalSettingsPanel from "./ApprovalSettingsPanel"

const get = vi.fn()
const put = vi.fn()
let admin = true
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), put: (...a: unknown[]) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermissions: () => admin, usePermission: () => admin }))
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ApprovalSettingsPanel /></QueryClientProvider>)
const U = "/api/v1/compliance-services/approval-settings"

describe("strict approval setting", () => {
  afterEach(cleanup)
  beforeEach(() => { admin = true; get.mockReset(); put.mockReset(); get.mockResolvedValue({ data: { data: { strictSelfApproval: false } } }); put.mockResolvedValue({ data: {} }) })

  it("switches strict approval on and saves it", async () => {
    wrap()
    await waitFor(() => expect(get).toHaveBeenCalled())
    fireEvent.click(await screen.findByLabelText("Nobody may approve their own work"))
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(put).toHaveBeenCalledWith(U, { strictSelfApproval: true }))
  })

  it("shows the saved value and hides Save from someone who is not an administrator", async () => {
    admin = false
    get.mockResolvedValue({ data: { data: { strictSelfApproval: true } } })
    wrap()
    const box = (await screen.findByLabelText("Nobody may approve their own work")) as HTMLInputElement
    await waitFor(() => expect(box.checked).toBe(true))
    expect(box.disabled).toBe(true)
    expect(screen.queryByText("Save")).toBeNull()
  })
})
