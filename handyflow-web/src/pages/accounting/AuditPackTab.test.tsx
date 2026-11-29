// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

let perms = new Set<string>()
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a) } }))
import AuditPackTab from "./AuditPackTab"

const run = (o = {}) => ({ id: "r1", engagementId: null, from: "2025-03-01", to: "2026-02-28", generatedBy: "u", generatedAt: "2026-11-01T08:00:00Z",
  packSha256: "abcdef0123456789abcdef0123456789", fileCount: 9, ...o })
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AuditPackTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["ACCOUNTING_READ", "AUDIT_ADMIN"])
  get.mockReset(); post.mockReset()
  get.mockResolvedValue({ data: { data: [run()] } })
  Object.assign(URL, { createObjectURL: vi.fn(() => "blob:x"), revokeObjectURL: vi.fn() })
})
afterEach(cleanup)

describe("AuditPackTab", () => {
  it("says what is needed when the person lacks audit rights, and asks for nothing", () => {
    perms = new Set(["ACCOUNTING_READ"])
    show()
    expect(screen.getByText(/needs audit administration rights/)).toBeTruthy()
    expect(get).not.toHaveBeenCalled()
  })

  it("lists the packs made and checks one against the books", async () => {
    post.mockResolvedValue({ data: { data: { matches: false, storedSha256: "a", currentSha256: "b", changedFiles: ["trial-balance.csv"] } } })
    show()
    expect((await screen.findByText(/2025-03-01 to 2026-02-28/)).textContent).toContain("2025-03-01")
    expect(screen.getByText(/fingerprint abcdef01…23456789/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: /Check pack 2025-03-01/ }))
    expect((await screen.findByText(/have changed since this pack was made/)).textContent).toContain("trial-balance.csv")
    expect(post).toHaveBeenCalledWith("/api/v1/accounting/audit-pack/runs/r1/verify")
  })

  it("refuses a period over two years before asking the server", async () => {
    show()
    await screen.findByText(/Packs made/)
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2024-01-01" } })
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-02" } })
    expect(screen.getByText("A pack covers at most two years")).toBeTruthy()
    expect((screen.getByRole("button", { name: "Build and download" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("builds the pack as a download and shows its fingerprint", async () => {
    post.mockResolvedValue({ data: new Blob(["zip"]), headers: { "x-audit-pack-sha256": "abcdef0123456789abcdef0123456789" } })
    show()
    await screen.findByText(/Packs made/)
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2025-03-01" } })
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-02-28" } })
    fireEvent.click(screen.getByRole("button", { name: "Build and download" }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/accounting/audit-pack")
    expect(post.mock.calls[0][1]).toEqual({ from: "2025-03-01", to: "2026-02-28", engagementId: null })
    expect((await screen.findByText(/Pack downloaded \(fingerprint abcdef01…23456789\)/)).textContent).toContain("Pack downloaded")
    expect(URL.createObjectURL).toHaveBeenCalled()
  })

  it("shows why a pack could not be built", async () => {
    post.mockRejectedValue({ response: { data: { message: "A pack covers at most two years" } } })
    show()
    await screen.findByText(/Packs made/)
    fireEvent.click(screen.getByRole("button", { name: "Build and download" }))
    expect((await screen.findByRole("alert")).textContent).toBeTruthy()
  })
})
