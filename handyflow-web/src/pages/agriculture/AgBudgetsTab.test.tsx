import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { cleanup, render, screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AgBudgetsTab, { Tile } from "./AgBudgetsTab"

const h = vi.hoisted(() => ({ confirm: vi.fn(), get: vi.fn(), post: vi.fn(), put: vi.fn(), del: vi.fn(), perms: [] as string[], userId: "bob" }))

vi.mock("../../api/client", () => ({ apiClient: { get: h.get, post: h.post, put: h.put, patch: vi.fn(), delete: h.del } }))
vi.mock("../../store/auth.store", () => ({
  useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: h.userId, permissions: h.perms } }),
}))
vi.mock("./agConfirm", () => ({ agConfirm: h.confirm }))
vi.mock("../../store/toast.store", () => ({ toast: { error: vi.fn(), success: vi.fn() }, errorMessage: (_e: unknown, f: string) => f }))

const ALL = ["AGRICULTURE_READ", "AGRICULTURE_FINANCE", "INVOICE_READ", "AGRICULTURE_BUDGET_MANAGE"]

const cats = (over: Record<string, Partial<{ budget: number | null; actual: number; difference: number; percent: number | null; state: string }>> = {}) =>
  ["REVENUE", "RECORDED_COSTS", "LABOUR", "EQUIPMENT", "FUEL", "OTHER_DIRECT"].map(category => ({
    category, budget: null, actual: 0, difference: 0, percent: null, state: "NOTHING", ...(over[category] ?? {}),
  }))

const maize = (o: Record<string, unknown> = {}) => ({
  enterpriseId: "e1", enterpriseName: "Maize", budgetCost: 1000, actualCost: 1500, budgetMargin: 4000, actualMargin: 2500,
  categories: cats({ FUEL: { budget: 1000, actual: 1500, difference: 500, percent: 150, state: "OVER" }, REVENUE: { budget: 5000, actual: 4000, difference: -1000, percent: 80, state: "BELOW_PLAN" } }), ...o,
})

const summary = (o: Record<string, unknown> = {}) => ({
  id: "b1", farmId: "f1", kind: "SEASON", seasonId: "s1", seasonName: "2027", periodStart: null, periodEnd: null, name: "Maize 2027", revision: 1, status: "DRAFT", preparedBy: "alice",
  preparedByName: "Alice", approvedByName: null, approvedAt: null, updatedAt: "2026-12-26T08:00:00Z", ...o,
})

function serve(sum: Record<string, unknown>) {
  const detail = { summary: sum, notes: null, lines: [{ enterpriseId: "e1", category: "FUEL", amount: 1000 }], enterprises: [maize()], total: maize({ enterpriseId: null, enterpriseName: "Whole season" }), notesAboutActuals: ["Actuals are worked out each time."] }
  h.get.mockImplementation((url: string) => {
    if (url.endsWith("/budgets")) return Promise.resolve({ data: [sum] })
    if (url.includes("/budgets/")) return Promise.resolve({ data: detail })
    if (url.endsWith("/seasons")) return Promise.resolve({ data: { content: [{ id: "s1", name: "2027" }] } })
    if (url.endsWith("/enterprises")) return Promise.resolve({ data: { content: [{ id: "e1", name: "Maize" }, { id: "e2", name: "Soya" }] } })
    return Promise.resolve({ data: [] })
  })
}

function show() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgBudgetsTab farmId="f1" /></QueryClientProvider>)
}
const openBudget = async () => { show(); await userEvent.click(await screen.findByRole("button", { name: "Maize 2027" })) }

afterEach(cleanup)
beforeEach(() => { vi.clearAllMocks(); h.confirm.mockResolvedValue(true); h.perms = ALL; h.userId = "bob"; h.post.mockResolvedValue({ data: { summary: { id: "b1" } } }); h.put.mockResolvedValue({ data: {} }); h.del.mockResolvedValue({ data: null }) })

describe("AgBudgetsTab", () => {
  it("without the finance and invoice rights it explains and asks the server for nothing", async () => {
    h.perms = ["AGRICULTURE_READ", "AGRICULTURE_BUDGET_MANAGE"]
    show()
    expect(await screen.findByText(/need the finance and invoice rights/i)).toBeTruthy()
    expect(h.get).not.toHaveBeenCalled()
  })

  it("shows the budgets of the farm", async () => {
    serve(summary())
    show()
    expect(await screen.findByRole("button", { name: "Maize 2027" })).toBeTruthy()
    expect(screen.getByText("Draft")).toBeTruthy()
  })

  it("shows over budget and below plan in words, not only colour", async () => {
    serve(summary({ status: "APPROVED", approvedByName: "Bob" }))
    await openBudget()
    expect((await screen.findAllByText("Over budget")).length).toBeGreaterThan(0)
    expect(screen.getAllByText("Below plan").length).toBeGreaterThan(0)
  })

  it("someone else's draft offers Approve, and approving asks first", async () => {
    serve(summary())
    await openBudget()
    await userEvent.click(await screen.findByRole("button", { name: "Approve" }))
    await waitFor(() => expect(h.confirm).toHaveBeenCalled())
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/budgets/b1/approve"))
  })

  it("your own draft is not offered Approve", async () => {
    h.userId = "alice"
    serve(summary())
    await openBudget()
    await screen.findByRole("button", { name: "Save lines" })
    expect(screen.queryByRole("button", { name: "Approve" })).toBeNull()
  })

  it("saving sends only the cells that have an amount, for the enterprise and category they were typed in", async () => {
    serve(summary())
    await openBudget()
    const cell = await screen.findByLabelText("Soya Labour budget")
    await userEvent.type(cell, "250,50")
    await userEvent.click(screen.getByRole("button", { name: "Save lines" }))
    await waitFor(() => expect(h.put).toHaveBeenCalled())
    const [url, body] = h.put.mock.calls[0] as [string, { lines: unknown[]; name: string }]
    expect(url).toBe("/api/v1/agriculture/budgets/b1/lines")
    expect(body.name).toBe("Maize 2027")
    expect(body.lines).toEqual(expect.arrayContaining([{ enterpriseId: "e2", category: "LABOUR", amount: 250.5 }, { enterpriseId: "e1", category: "FUEL", amount: 1000 }]))
    expect(body.lines).toHaveLength(2)
  })

  it("saving after only renaming the budget keeps the lines already held", async () => {
    serve(summary())
    await openBudget()
    const name = await screen.findByLabelText("Budget name")
    await userEvent.type(name, " v2")
    await userEvent.click(screen.getByRole("button", { name: "Save lines" }))
    await waitFor(() => expect(h.put).toHaveBeenCalled())
    const body = h.put.mock.calls[0][1] as { name: string; lines: unknown[] }
    expect(body.name).toBe("Maize 2027 v2")
    expect(body.lines).toEqual([{ enterpriseId: "e1", category: "FUEL", amount: 1000 }])
  })

  it("starting a date-range budget sends the dates and no season", async () => {
    serve(summary())
    show()
    await userEvent.click(await screen.findByRole("button", { name: /New budget/ }))
    await userEvent.selectOptions(screen.getByLabelText(/Budget for/), "PERIOD")
    await userEvent.type(screen.getByLabelText(/From/), "2027-03-01")
    await userEvent.type(screen.getByLabelText(/To/), "2028-02-28")
    await userEvent.type(screen.getByLabelText(/Name/), "Livestock FY28")
    await userEvent.click(screen.getByRole("button", { name: "Start budget" }))
    await waitFor(() => expect(h.post).toHaveBeenCalled())
    expect(h.post.mock.calls[0][0]).toBe("/api/v1/agriculture/farms/f1/budgets")
    expect(h.post.mock.calls[0][1]).toEqual({ periodStart: "2027-03-01", periodEnd: "2028-02-28", name: "Livestock FY28" })
  })

  it("a date range that ends before it starts cannot be started", async () => {
    serve(summary())
    show()
    await userEvent.click(await screen.findByRole("button", { name: /New budget/ }))
    await userEvent.selectOptions(screen.getByLabelText(/Budget for/), "PERIOD")
    await userEvent.type(screen.getByLabelText(/From/), "2028-03-01")
    await userEvent.type(screen.getByLabelText(/To/), "2027-02-28")
    await userEvent.type(screen.getByLabelText(/Name/), "x")
    expect((screen.getByRole("button", { name: "Start budget" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("a budget shows the whole-budget direct costs and gross margin up top, with the difference in words", async () => {
    serve(summary({ status: "APPROVED", approvedByName: "Bob" }))
    await openBudget()
    expect(await screen.findByText("Whole budget: direct costs")).toBeTruthy()
    expect(screen.getByText("Whole budget: gross margin")).toBeTruthy()
    expect(screen.getByText(/500,00 above budget/)).toBeTruthy()       // costs 1 500 against 1 000
    expect(screen.getByText(/1.500,00 below budget|1 500,00 below budget/)).toBeTruthy()   // margin 2 500 against 4 000
  })

  it("the list shows each status as a word in a chip, and every table says what its first column is", async () => {
    serve(summary({ status: "APPROVED", approvedByName: "Bob" }))
    await openBudget()
    const approved = (await screen.findAllByText("Approved"))[0]
    expect(approved.tagName).toBe("SPAN")
    expect(approved.style.borderRadius).toBe("999px")
    expect((await screen.findAllByText("Category")).length).toBeGreaterThanOrEqual(2)
  })

  it("Print opens the printable budget, and says so when the browser blocks the window", async () => {
    serve(summary({ status: "APPROVED", approvedByName: "Bob" }))
    const write = vi.fn()
    const open = vi.spyOn(window, "open").mockReturnValue({ document: { open: vi.fn(), write, close: vi.fn() }, focus: vi.fn(), print: vi.fn() } as unknown as Window)
    await openBudget()
    await userEvent.click(await screen.findByRole("button", { name: /Print/ }))
    expect(open).toHaveBeenCalled()
    expect(String(write.mock.calls[0][0])).toContain("Budget versus actual")
    open.mockReturnValue(null)
    await userEvent.click(screen.getByRole("button", { name: /Print/ }))
    expect(await screen.findByRole("alert")).toBeTruthy()
    open.mockRestore()
  })

  it("a bad amount blocks saving", async () => {
    serve(summary())
    await openBudget()
    await userEvent.type(await screen.findByLabelText("Soya Fuel budget"), "-5")
    expect((screen.getByRole("button", { name: "Save lines" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("an approved budget is read-only and can be revised", async () => {
    serve(summary({ status: "APPROVED", approvedByName: "Bob" }))
    await openBudget()
    await screen.findByRole("button", { name: /Revise/ })
    expect(screen.queryByLabelText("Soya Labour budget")).toBeNull()
    expect(screen.queryByRole("button", { name: "Save lines" })).toBeNull()
    await userEvent.click(screen.getByRole("button", { name: /Revise/ }))
    await waitFor(() => expect(h.post).toHaveBeenCalledWith("/api/v1/agriculture/budgets/b1/revise"))
  })

  it("deleting a draft asks first and does nothing if the person says no", async () => {
    serve(summary())
    h.confirm.mockResolvedValue(false)
    await openBudget()
    await userEvent.click(await screen.findByRole("button", { name: "Delete draft" }))
    await waitFor(() => expect(h.confirm).toHaveBeenCalled())
    expect(h.del).not.toHaveBeenCalled()
  })
})

describe("Tile", () => {
  it("a cost above budget and a margin below budget are the bad direction (red, bold); the other directions are not", () => {
    render(<div><Tile label="c1" budget={100} actual={150} higherIsBetter={false} /><Tile label="c2" budget={100} actual={80} higherIsBetter={false} />
      <Tile label="m1" budget={100} actual={80} higherIsBetter /><Tile label="m2" budget={100} actual={150} higherIsBetter /></div>)
    const spans = screen.getAllByText(/budget$/).filter(e => e.tagName === "SPAN")
    const [c1, c2, m1, m2] = spans
    expect(c1.textContent).toContain("above budget"); expect(c1.style.color).not.toBe("")
    expect(c2.textContent).toContain("below budget"); expect(c2.style.color).toBe("")
    expect(m1.textContent).toContain("below budget"); expect(m1.style.color).not.toBe("")
    expect(m2.textContent).toContain("above budget"); expect(m2.style.color).toBe("")
  })
  it("equal figures say on budget, in normal weight", () => {
    render(<Tile label="x" budget={100} actual={100} higherIsBetter={false} />)
    const s = screen.getByText("on budget")
    expect(s.style.fontWeight).toBe("400"); expect(s.style.color).toBe("")
  })
})
