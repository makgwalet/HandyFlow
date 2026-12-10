// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { FindingExternalShare } from "./FindingExternalShare"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient()}>{ui}</QueryClientProvider>)
const F = "/api/v1/internal-audit/findings/f1"
const ui = (o: any = {}) => <FindingExternalShare findingId="f1" engagementId="e1" status="CLOSED" visibility="INTERNAL_ONLY" canShare canWithdraw {...o} />

describe("FindingExternalShare", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); api.post.mockResolvedValue({ data: {} }) })
  afterEach(cleanup)

  it("shows nothing for a finding that is not closed", () => {
    const { container } = wrap(ui({ status: "IN_PROGRESS" }))
    expect(container.textContent).toBe("")
  })

  it("shares a closed finding only with a reason", async () => {
    wrap(ui())
    fireEvent.click(screen.getByRole("button", { name: "Share with external auditors" }))
    const go = screen.getByRole("button", { name: "Confirm: share" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why it is shared with external auditors"), { target: { value: "Auditor asked" } })
    fireEvent.click(go)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${F}/share-externally`, { reason: "Auditor asked" }))
  })

  it("can stop showing a shared finding, and offers nothing without the roles", async () => {
    wrap(ui({ visibility: "SHARED", sharingReason: "Auditor asked" }))
    expect(screen.getByText(/Shown to external auditors: Auditor asked/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Stop showing to external auditors" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${F}/withdraw-sharing`))
    cleanup()
    wrap(ui({ canShare: false, canWithdraw: false }))
    expect(screen.queryByRole("button")).toBeNull()
    expect(screen.getByText(/Private to your business/)).toBeTruthy()
  })
})
