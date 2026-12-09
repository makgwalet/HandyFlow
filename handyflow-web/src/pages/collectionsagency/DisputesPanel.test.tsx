// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import DisputesPanel from "./DisputesPanel"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const row = (o: any = {}) => ({ id: "d1", debtorAccountId: "a1", debtorName: "J", accountReference: null, raisedDate: "2026-12-01", raisedVia: "DEBTOR", reason: "I never bought this", status: "OPEN", outcome: null, resolutionNote: null, resolvedAt: null, ...o })
function mount(rows: any[], status = "DISPUTED", canManage = true) {
  api.get.mockResolvedValue({ data: rows }); api.post.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><DisputesPanel accountId="a1" status={status} canManage={canManage} /></QueryClientProvider>)
}

describe("DisputesPanel", () => {
  beforeEach(() => { api.get.mockReset(); api.post.mockReset() })
  afterEach(() => cleanup())

  it("tells staff not to pursue an account under dispute", async () => {
    mount([row()])
    expect(await screen.findByText(/Do not pursue the debtor/)).toBeTruthy()
    expect(screen.getByText(/I never bought this/)).toBeTruthy()
  })

  it("records a dispute only with a reason", async () => {
    mount([], "IN_PROGRESS")
    const btn = (await screen.findByText("Record dispute")) as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/What is disputed/), { target: { value: "Wrong person" } })
    expect(btn.disabled).toBe(false)
    fireEvent.click(btn)
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][0]).toMatch(/debtor-accounts\/a1\/disputes$/)
    expect(api.post.mock.calls[0][1]).toEqual({ raisedVia: "DEBTOR", reason: "Wrong person" })
  })

  it("resolves only with an outcome and a note", async () => {
    mount([row()])
    const btn = (await screen.findByText("Resolve dispute")) as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/How did it end/), { target: { value: "DEBT_STANDS" } })
    fireEvent.change(screen.getByLabelText(/Why did it end/), { target: { value: "Proof of purchase supplied" } })
    expect(btn.disabled).toBe(false)
    fireEvent.click(btn)
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    expect(api.post.mock.calls[0][0]).toMatch(/disputes\/d1\/resolve$/)
    expect(api.post.mock.calls[0][1]).toEqual({ outcome: "DEBT_STANDS", note: "Proof of purchase supplied" })
  })

  it("shows the server's reason when it refuses", async () => {
    mount([row()])
    api.post.mockRejectedValue({ response: { data: { message: "This dispute is already resolved." } } })
    fireEvent.change(await screen.findByLabelText(/How did it end/), { target: { value: "DEBT_STANDS" } })
    fireEvent.change(screen.getByLabelText(/Why did it end/), { target: { value: "x" } })
    fireEvent.click(screen.getByText("Resolve dispute"))
    expect(await screen.findByText(/already resolved/)).toBeTruthy()
  })

  it("is hidden for a finished account with no history, and read-only without manage", async () => {
    mount([], "RECOVERED")
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByText(/Disputes/)).toBeNull()
    cleanup()
    mount([row()], "DISPUTED", false)
    expect(await screen.findByText(/Do not pursue/)).toBeTruthy()
    expect(screen.queryByText("Resolve dispute")).toBeNull()
  })
})
