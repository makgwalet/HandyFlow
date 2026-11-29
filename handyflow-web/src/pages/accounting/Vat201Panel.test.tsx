// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: {
  get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: (...a: unknown[]) => put(...a) } }))
let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
import Vat201Panel from "./Vat201Panel"
import { BOX_ROWS, ENTRY_KEYS } from "./vat201.logic"

const zeroBoxes = Object.fromEntries(BOX_ROWS.map(r => [r.key, 0]))
const entries = Object.fromEntries(ENTRY_KEYS.map(k => [k, null]))
const ret = (over: Record<string, unknown> = {}) => ({
  periodId: "p1", periodStart: "2026-09-01", periodEnd: "2026-10-31", status: "OPEN", ratePercent: 15,
  ledgerOutputVat: 1500, ledgerInputVat: 450, entries, boxes: { ...zeroBoxes, b20: 1050 },
  problems: [], warnings: [], closeProblems: [], attachedAt: null, closedAt: null, ...over })

const calls = { close: vi.fn(), dismiss: vi.fn(), changed: vi.fn() }
const show = (status = "OPEN") => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <Vat201Panel period={{ id: "p1", periodStart: "2026-09-01", periodEnd: "2026-10-31", status }}
      onRequestClose={calls.close} onDismiss={calls.dismiss} onChanged={calls.changed} />
  </QueryClientProvider>)
const serve = (r: object) => get.mockResolvedValue({ data: { data: r } })

beforeEach(() => {
  get.mockReset(); post.mockReset(); put.mockReset(); Object.values(calls).forEach(c => c.mockReset())
  perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_MANAGE", "ACCOUNTING_ADMIN", "ACCOUNTING_PERIOD_REOPEN"])
  serve(ret()); put.mockResolvedValue({ data: {} }); post.mockResolvedValue({ data: {} })
})
afterEach(cleanup)

describe("Vat201Panel", () => {
  it("shows the ledger totals and every box of the return", async () => {
    show()
    expect((await screen.findByLabelText("VAT201 boxes")).querySelectorAll("tr").length).toBe(BOX_ROWS.length)
    expect(screen.getByText(/Payable to SARS/)).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/vat-periods/p1/vat201")
  })

  it("saves typed entries, blank as null, and says the attachment was cleared when one existed", async () => {
    serve(ret({ attachedAt: "2026-11-01T10:00:00Z" }))
    show()
    fireEvent.change(await screen.findByLabelText(/Box 1A/), { target: { value: "1 150,00" } })
    fireEvent.click(screen.getByRole("button", { name: "Save entries" }))
    await waitFor(() => expect(put).toHaveBeenCalled())
    const [url, body] = put.mock.calls[0]
    expect(url).toBe("/api/v1/accounting/vat-periods/p1/vat201-entries")
    expect(body.box1A).toBe(1150); expect(body.box2).toBeNull()
    expect((await screen.findByRole("status")).textContent).toMatch(/attached figures were cleared/)
  })

  it("will not save or attach with something unreadable typed, and names the box", async () => {
    show()
    fireEvent.change(await screen.findByLabelText(/Box 5 /), { target: { value: "abc" } })
    expect((screen.getByRole("button", { name: "Save entries" }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText(/Box 5 must be an amount/)).toBeTruthy()
  })

  it("will not attach with unsaved entries", async () => {
    show()
    expect((await screen.findByRole("button", { name: "Attach VAT201" }) as HTMLButtonElement).disabled).toBe(false)
    fireEvent.change(screen.getByLabelText(/Box 2 /), { target: { value: "10" } })
    expect((screen.getByRole("button", { name: "Attach VAT201" }) as HTMLButtonElement).disabled).toBe(true)
    expect((screen.getByRole("button", { name: "Close period…" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("attaches, and shows the server's reason when it refuses", async () => {
    show()
    fireEvent.click(await screen.findByRole("button", { name: "Attach VAT201" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/vat-periods/p1/attach-vat201"))
    expect((await screen.findByRole("status")).textContent).toMatch(/attached/)
    post.mockRejectedValueOnce({ response: { data: { message: "Box 4 is negative" } } })
    fireEvent.click(screen.getByRole("button", { name: /Attach/ }))
    expect((await screen.findByRole("alert")).textContent).toBe("Box 4 is negative")
  })

  it("lists what blocks closing, and hands closing to the confirm step", async () => {
    serve(ret({ closeProblems: ["Attach the VAT201 first"], warnings: ["Box 1 differs"] }))
    show()
    expect(await screen.findByText("Attach the VAT201 first")).toBeTruthy()
    expect(screen.getByText("Box 1 differs")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Close period…" }))
    expect(calls.close).toHaveBeenCalledTimes(1)
  })

  it("hides the editing and closing buttons without the permissions", async () => {
    perms = new Set(["ACCOUNTING_READ"])
    show()
    await screen.findByLabelText("VAT201 boxes")
    for (const n of ["Save entries", "Attach VAT201", "Close period…", "Reopen period…"]) expect(screen.queryByRole("button", { name: n })).toBeNull()
    expect((screen.getByLabelText(/Box 1A/) as HTMLInputElement).disabled).toBe(true)
  })

  it("needs a reason to reopen a closed period, and sends it trimmed", async () => {
    serve(ret({ status: "CLOSED", closedAt: "2026-11-02T10:00:00Z" }))
    show("CLOSED")
    expect(screen.queryByRole("button", { name: "Close period…" })).toBeNull()
    fireEvent.click(await screen.findByRole("button", { name: "Reopen period…" }))
    const go = screen.getByRole("button", { name: "Reopen" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Why is this period/), { target: { value: "short" } })
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Why is this period/), { target: { value: "  A supplier invoice was missed  " } })
    expect(go.disabled).toBe(false)
    fireEvent.click(go)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/accounting/vat-periods/p1/reopen", { reason: "A supplier invoice was missed" }))
  })

  it("does not offer reopen without the reopen permission, or on an open period", async () => {
    serve(ret({ status: "CLOSED" })); perms = new Set(["ACCOUNTING_READ", "ACCOUNTING_ADMIN"])
    show("CLOSED")
    await screen.findByLabelText("VAT201 boxes")
    expect(screen.queryByRole("button", { name: "Reopen period…" })).toBeNull()
    cleanup(); perms = new Set(["ACCOUNTING_PERIOD_REOPEN"]); serve(ret())
    show()
    await screen.findByLabelText("VAT201 boxes")
    expect(screen.queryByRole("button", { name: "Reopen period…" })).toBeNull()
  })
})
