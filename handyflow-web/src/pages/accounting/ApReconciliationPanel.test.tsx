// @vitest-environment jsdom
import { afterEach, describe, it, expect, vi } from "vitest"
import { cleanup, render, screen } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
import ApReconciliationPanel from "./ApReconciliationPanel"

const show = (bills: number) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ApReconciliationPanel billsOwed={bills} /></QueryClientProvider>)
afterEach(() => { cleanup(); get.mockReset() })

describe("ApReconciliationPanel", () => {
  it("says so when payables in the ledger equal the open bills", async () => {
    get.mockResolvedValue({ data: { data: [{ accountCode: "2010", balance: -800 }] } })
    show(800)
    expect((await screen.findByRole("status")).textContent).toContain("agree")
  })
  it("shows the difference and a hint when they differ", async () => {
    get.mockResolvedValue({ data: { data: [{ accountCode: "2010", balance: -1000 }] } })
    show(800)
    const box = await screen.findByRole("status")
    expect(box.textContent).toMatch(/differ by R 200,00/)
    expect(box.textContent).toContain("more is owed than the bills show")
  })
  it("shows nothing when the ledger cannot be read", async () => {
    get.mockRejectedValue({ response: { status: 403 } })
    show(800)
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByRole("status")).toBeNull()
  })
  it("shows nothing when there is no payables account, rather than claiming agreement", async () => {
    get.mockResolvedValue({ data: { data: [{ accountCode: "1100", balance: 5 }] } })
    show(0)
    await new Promise(r => setTimeout(r, 30))
    expect(screen.queryByRole("status")).toBeNull()
  })
})
