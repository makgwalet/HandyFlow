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
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${F}/share-externally`, { reason: "Auditor asked", engagementId: null }))
  })

  it("can stop showing a shared finding, and offers nothing without the roles", async () => {
    wrap(ui({ visibility: "SHARED", sharingReason: "Auditor asked" }))
    expect(screen.getByText(/Shown to every auditor of the business: Auditor asked/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Stop showing to external auditors" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${F}/withdraw-sharing`))
    cleanup()
    wrap(ui({ canShare: false, canWithdraw: false }))
    expect(screen.queryByRole("button")).toBeNull()
    expect(screen.getByText(/Private to your business/)).toBeTruthy()
  })

  it("can limit a finding to one engagement and names the scope once shared", async () => {
    api.get.mockResolvedValue({ data: { data: [{ id: "en1", name: "FY2026 audit", firmName: "Smith & Co", status: "ACTIVE" }, { id: "en0", name: "Old", firmName: "X", status: "ARCHIVED" }] } })
    wrap(ui())
    fireEvent.click(screen.getByRole("button", { name: "Share with external auditors" }))
    const sel = (await screen.findByLabelText("Who sees this finding")) as HTMLSelectElement
    await waitFor(() => expect(sel.options.length).toBe(2))
    fireEvent.change(sel, { target: { value: "en1" } })
    fireEvent.change(screen.getByLabelText("Why it is shared with external auditors"), { target: { value: "FY2026 audit" } })
    fireEvent.click(screen.getByRole("button", { name: "Confirm: share" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${F}/share-externally`, { reason: "FY2026 audit", engagementId: "en1" }))
    cleanup()
    wrap(ui({ visibility: "SHARED", sharingReason: "FY2026 audit", externalEngagementId: "en1" }))
    expect(await screen.findByText(/Shown to auditors on FY2026 audit \(Smith & Co\)/)).toBeTruthy()
  })
})
