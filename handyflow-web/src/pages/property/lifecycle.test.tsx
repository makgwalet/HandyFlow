// The lease lifecycle panel: steps offered, reason/evidence rules, history.
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const posts: unknown[] = []
const view = { leaseId: "l1", status: "ACTIVE", lifecycle: "NOTICE_GIVEN", workflowOn: true, next: ["ACTIVE", "TERMINATED"],
  history: [{ from: "ACTIVE", to: "NOTICE_GIVEN", reason: "Tenant gave notice", evidence: null, by: "MANAGER", at: "2026-12-10T08:00:00Z" }] }
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async () => ({ status: 200, data: { data: view } })),
  post: vi.fn(async (_u: string, b: unknown) => { posts.push(b); return { status: 200, data: { data: view } } }),
} }))
import LeaseLifecyclePanel from "./LeaseLifecyclePanel"
afterEach(() => { cleanup(); posts.length = 0 })
const wrap = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><LeaseLifecyclePanel leaseId="l1" /></QueryClientProvider>)

describe("lease lifecycle panel", () => {
  it("shows the stage, the allowed steps and the history", async () => {
    wrap()
    await waitFor(() => expect(screen.getByText("Notice given")).toBeTruthy())
    expect(screen.getByText("Back to active")).toBeTruthy(); expect(screen.getByText("End the lease")).toBeTruthy()
    expect(screen.getByText(/Tenant gave notice/)).toBeTruthy()
  })
  it("ending a lease needs a reason and evidence before Confirm works", async () => {
    wrap()
    fireEvent.click(await screen.findByText("End the lease"))
    const confirm = screen.getByText("Confirm") as HTMLButtonElement
    expect(confirm.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Notice period over" } })
    expect(confirm.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Supporting evidence"), { target: { value: "Letter 12 Dec" } })
    expect(confirm.disabled).toBe(false)
    fireEvent.click(confirm)
    await waitFor(() => expect(posts.length).toBe(1))
    expect(posts[0]).toEqual({ to: "TERMINATED", reason: "Notice period over", evidence: "Letter 12 Dec" })
  })
})
