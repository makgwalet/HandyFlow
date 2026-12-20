// Owner bank approvals and the access check (PR-26).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const calls: { url: string; body?: unknown }[] = []
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => {
    if (url.endsWith("/owner-bank")) return { status: 200, data: { data: [
      { ownerId: "o1", owner: "Mr Dube", bankName: "FNB", branchCode: "250655", accountLast4: "7890", holdUntil: null, pending: { id: "c1", bankName: "ABSA", branchCode: "632005", accountLast4: "1111", newAccount: true, requestedAt: "2026-12-20T08:00:00Z", requestedBy: "u1" } },
      { ownerId: "o2", owner: "Ms Naidoo", bankName: "FNB", branchCode: "250655", accountLast4: "2222", holdUntil: null, pending: null }] } }
    if (url.endsWith("/access-check")) return { status: 200, data: { data: [{ userId: "u1", user: "Sam Owner", pair: "MONEY_AND_APPROVE", why: "Can record money and also approve the changes, waivers and refunds that others raise." }] } }
    return { status: 200, data: { data: [] } }
  }),
  post: vi.fn(async (url: string, body: unknown) => { calls.push({ url, body }); return { status: 200, data: { data: [] } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import OwnerBankPanel from "./OwnerBankPanel"
import AccessCheckPanel from "./AccessCheckPanel"
afterEach(() => { cleanup(); calls.length = 0 })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("owner bank approvals", () => {
  it("lists only owners with a waiting change and approves it", async () => {
    wrap(<OwnerBankPanel />)
    expect(await screen.findByText("Mr Dube")).toBeTruthy()
    expect(screen.queryByText("Ms Naidoo")).toBeNull()
    fireEvent.click(screen.getByText("Approve"))
    await waitFor(() => expect(calls.length).toBe(1))
    expect(calls[0].url).toContain("/owner-bank/c1/decision")
    expect(calls[0].body).toEqual({ approve: true, note: "" })
  })
})

describe("access check", () => {
  it("shows who holds both permissions and says nothing is blocked", async () => {
    wrap(<AccessCheckPanel />)
    expect(await screen.findByText("Sam Owner")).toBeTruthy()
    expect(screen.getByText(/Nothing is blocked/)).toBeTruthy()
  })
})
