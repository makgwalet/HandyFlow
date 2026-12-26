import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { cleanup, render, screen } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import AgInventoryTab from "./AgInventoryTab"
import { AgTabs } from "./agUi"

const h = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: { get: h.get, post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() } }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: (s: unknown) => unknown) => sel({ user: { userId: "u", permissions: ["AGRICULTURE_READ"] } }) }))
vi.mock("./agConfirm", () => ({ agConfirm: vi.fn() }))
vi.mock("../../store/toast.store", () => ({ toast: { error: vi.fn(), success: vi.fn() }, errorMessage: (_e: unknown, f: string) => f }))

const item = (id: string, name: string, below: boolean) => ({ id, farmId: "f1", itemName: name, category: "FEED", unitOfMeasure: "bag", currentQuantity: 8, reorderLevel: 20, belowReorderLevel: below, unitCost: null, supplier: null, packSizeKg: null, costPerKg: null, status: "ACTIVE" })

afterEach(cleanup)
beforeEach(() => { vi.clearAllMocks() })

describe("stock list", () => {
  it("an item below its reorder level says Low stock in words on its own row, and an item above it does not", async () => {
    h.get.mockResolvedValue({ data: { content: [item("i1", "Lick supplement", true), item("i2", "Maize seed", false)], totalElements: 2 } })
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgInventoryTab farmId="f1" /></QueryClientProvider>)
    await screen.findByText("Maize seed")
    const chips = screen.getAllByText("Low stock")
    expect(chips).toHaveLength(1)
    expect(chips[0].closest("div")?.parentElement?.textContent).toContain("Lick supplement")
  })
})

describe("AgTabs", () => {
  it("the tab bar scrolls sideways only (no stray vertical scroll arrows)", () => {
    render(<AgTabs label="x" tabs={[{ key: "a", label: "A" }, { key: "b", label: "B" }]} active="a" onChange={() => undefined} />)
    const bar = screen.getByRole("tablist")
    expect(bar.style.overflowX).toBe("auto")
    expect(bar.style.overflowY).toBe("hidden")
  })
})

describe("agriculture.css", () => {
  const css = readFileSync("src/styles/agriculture.css", "utf8")
  it("on a phone the headline figure rows show two to a line and table cells after the first stay on one line", () => {
    expect(css).toMatch(/max-width: 560px[\s\S]*minmax\(170px, 1fr\)[\s\S]*repeat\(2, minmax\(0, 1fr\)\)/)
    expect(css).toContain('[style*="minmax(150px, 1fr)"]')
    expect(css).toMatch(/table td:not\(:first-child\)[^{]*\{ white-space: nowrap; \}/)
  })
  it("a wide tab bar uses a slim scrollbar", () => { expect(css).toContain('[role="tablist"] { scrollbar-width: thin; }') })
})
