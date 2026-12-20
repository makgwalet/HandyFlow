// Tenant requests: the portal form and the staff answer panel (PR-19).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const posts: { url: string; body: unknown }[] = []
const pending = { id: "r1", leaseId: "l1", lessee: "T Tenant", unit: "4B", kind: "TERMINATION", wantedDate: "2027-05-31", note: "Moving to Cape Town", status: "PENDING", requestedAt: "2027-04-01T08:00:00Z", decidedAt: null, decisionNote: null }
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async () => ({ status: 200, data: { data: [pending] } })),
  post: vi.fn(async (url: string, body: unknown) => { posts.push({ url, body }); return { status: 200, data: { data: pending } } }),
  delete: vi.fn(async () => ({ status: 200, data: {} })),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
import LeaseRequestsPanel from "./LeaseRequestsPanel"
import PropPortalRequests from "../property-portal/PropPortalRequests"
afterEach(() => { cleanup(); posts.length = 0 })
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("staff answer panel", () => {
  it("shows the request and needs a reason to decline", async () => {
    wrap(<LeaseRequestsPanel leaseId="l1" />)
    expect(await screen.findByText(/Moving to Cape Town/)).toBeTruthy()
    fireEvent.click(screen.getByText("Decline"))
    const send = screen.getByText("Send decline") as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Answer note"), { target: { value: "Building is being sold" } })
    expect(send.disabled).toBe(false)
    fireEvent.click(send)
    await waitFor(() => expect(posts.length).toBe(1))
    expect(posts[0].url).toContain("/lease-requests/r1/decision")
    expect(posts[0].body).toEqual({ accept: false, note: "Building is being sold" })
  })
  it("accepting needs no note", async () => {
    wrap(<LeaseRequestsPanel leaseId="l1" />)
    fireEvent.click(await screen.findByText("Accept"))
    fireEvent.click(screen.getByText("Send acceptance"))
    await waitFor(() => expect(posts[0].body).toEqual({ accept: true, note: undefined }))
  })
})

describe("tenant form", () => {
  it("sends a termination request with a date", async () => {
    wrap(<PropPortalRequests leaseId="l1" readOnly={false} />)
    fireEvent.click(await screen.findByText("I want to end my lease"))
    const send = screen.getByText("Send request") as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(document.querySelector("input[type=date]") as HTMLInputElement, { target: { value: "2027-06-30" } })
    fireEvent.click(send)
    await waitFor(() => expect(posts.length).toBe(1))
    expect(posts[0].body).toEqual({ kind: "TERMINATION", wantedDate: "2027-06-30", note: undefined })
  })
  it("offers no buttons after the lease has ended", async () => {
    wrap(<PropPortalRequests leaseId="l1" readOnly />)
    await screen.findByText(/Waiting for an answer/)
    expect(screen.queryByText("I want to end my lease")).toBeNull()
    expect(screen.queryByText("Withdraw this request")).toBeNull()
  })
})
