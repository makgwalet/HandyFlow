// The owner portal pages and the staff invite modal (PR-21).
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter } from "react-router-dom"

const downloads: string[] = []
const posts: { url: string; body: unknown }[] = []
const OWNER = "o1"
const summary = { ownerId: OWNER, name: "Mr Naidoo", agency: "Cape Lets", reserveHeld: 2000, arrearsTotal: 8500,
  properties: [{ name: "Rose Court", units: 4, occupied: 3 }], arrears: [{ property: "Rose Court", unit: "2B", lessee: "T Tenant", owing: 8500 }] }
const statements = [{ id: "s1", year: 2027, month: 1, number: "OS-2027-00001", collected: 20000, commission: 1840, expenses: 500, reserve: 2000, payout: 15660, carriedForward: 0, status: "PAID", paidOn: "2027-02-03" }]
const leases = [{ leaseId: "l1", property: "Rose Court", unit: "2B", lessee: "T Tenant", version: 1, executedAt: "2027-01-02T08:00:00Z" }]

vi.mock("../../api/propertyPortal.client", () => ({
  propPortalClient: {
    get: vi.fn(async (url: string) => ({ status: 200, data: { data: url.endsWith("/mine") ? [{ ownerId: OWNER, name: "Mr Naidoo", agency: "Cape Lets" }] : url.endsWith("/summary") ? summary : url.endsWith("/statements") ? statements : leases } })),
    post: vi.fn(async (url: string, body: unknown) => { posts.push({ url, body }); return { status: 200, data: { data: { token: "t", userId: "u", email: "o@x.co", fullName: "Mr Naidoo" } } } }),
  },
  portalData: (r: { data?: { data?: unknown } }) => r.data?.data ?? r.data,
  portalDownload: vi.fn(async (path: string) => { downloads.push(path) }),
}))
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async () => ({ status: 200, data: { data: [{ id: "g1", email: "o@x.co", status: "ACTIVE", invitedAt: "2027-01-01T08:00:00Z", acceptedAt: "2027-01-02T08:00:00Z" }] } })),
  post: vi.fn(async (url: string, body: unknown) => { posts.push({ url, body }); return { status: 200, data: { data: {} } } }),
} }))
let token: string | null = "tok"
vi.mock("../../store/portalAuth.store", () => ({ usePortalAuthStore: (sel: (s: unknown) => unknown) => sel({ token, setAuth: vi.fn(), logout: vi.fn() }) }))
import { OwnerPortalHomePage, OwnerPortalAcceptPage } from "../property-owner/OwnerPortalPages"
import OwnerPortalAccess from "./OwnerPortalAccess"
afterEach(() => { cleanup(); downloads.length = 0; posts.length = 0; token = "tok" })
const wrap = (ui: React.ReactElement, at = "/") => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}>{ui}</MemoryRouter></QueryClientProvider>)

describe("owner portal", () => {
  it("shows what is owing, the statements and the signed leases", async () => {
    wrap(<OwnerPortalHomePage />)
    expect(await screen.findByText("Mr Naidoo")).toBeTruthy()
    expect(screen.getByText("3 of 4 units let")).toBeTruthy()
    expect(screen.getByText("T Tenant", { selector: "td" })).toBeTruthy()
    expect(screen.getByText(/OS-2027-00001/)).toBeTruthy()
    expect(screen.getByText(/signed/)).toBeTruthy()
  })
  it("downloads a statement and a lease through the portal client", async () => {
    wrap(<OwnerPortalHomePage />)
    fireEvent.click(await screen.findByText("PDF"))
    fireEvent.click(screen.getByText("Download"))
    await waitFor(() => expect(downloads.length).toBe(2))
    expect(downloads[0]).toContain("/owner/o1/statements/s1/pdf")
    expect(downloads[1]).toContain("/owner/o1/leases/l1/pdf")
  })
  it("has no buttons that change anything", async () => {
    wrap(<OwnerPortalHomePage />)
    await screen.findByText("Mr Naidoo")
    for (const w of [/pay/i, /issue/i, /delete/i, /edit/i]) expect(screen.queryByRole("button", { name: w })).toBeNull()
  })
  it("sends a signed-out visitor to sign in", () => {
    token = null
    const { container } = wrap(<OwnerPortalHomePage />)
    expect(container.textContent).not.toContain("Owner portal")
  })
  it("a signed-in owner can add the invite to their account", async () => {
    wrap(<OwnerPortalAcceptPage />, "/property-owner/accept?token=abc")
    fireEvent.click(await screen.findByText("Add to my account"))
    await waitFor(() => expect(posts.length).toBe(1))
    expect(posts[0].url).toContain("/owner/accept")
    expect(posts[0].body).toEqual({ token: "abc" })
  })
  it("a new owner must give matching passwords", async () => {
    token = null
    wrap(<OwnerPortalAcceptPage />, "/property-owner/accept?token=abc")
    fireEvent.change(screen.getByLabelText(/full name/i), { target: { value: "Mr Naidoo" } })
    fireEvent.change(screen.getByLabelText(/Choose a password/i), { target: { value: "a-good-pass-2027" } })
    fireEvent.change(screen.getByLabelText(/Confirm password/i), { target: { value: "different-pass-1" } })
    fireEvent.click(screen.getByText("Create my account"))
    expect(await screen.findByText("The passwords do not match.")).toBeTruthy()
    expect(posts.length).toBe(0)
  })
})

describe("staff invite", () => {
  it("lists who has access and sends an invitation", async () => {
    wrap(<OwnerPortalAccess ownerId={OWNER} ownerName="Mr Naidoo" email="o@x.co" canEdit onClose={() => {}} />)
    expect(await screen.findByText("Has access")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Invite email"), { target: { value: "wife@x.co" } })
    fireEvent.click(screen.getByText("Send invitation"))
    await waitFor(() => expect(posts.length).toBe(1))
    expect(posts[0].url).toContain("/owners/o1/portal-access")
    expect(posts[0].body).toEqual({ email: "wife@x.co" })
  })
})
