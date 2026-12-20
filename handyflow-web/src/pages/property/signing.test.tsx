// Lease signing screens: the staff panel and the public signing page.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup, fireEvent } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"

const posts: { url: string; body: unknown }[] = []
let signing: unknown
let linkView: unknown
vi.mock("../../api/client", () => ({ apiClient: {
  get: vi.fn(async (url: string) => {
    if (url.includes("/api/v1/sign/property/")) { if (linkView === "bad") throw { response: { status: 400, data: { message: "This signing link is not valid. Ask for a new one." } } }; return { status: 200, data: { data: linkView } } }
    return { status: 200, data: { data: signing } }
  }),
  post: vi.fn(async (url: string, body: unknown) => { posts.push({ url, body }); return { status: 200, data: { data: url.endsWith("/otp") ? { phone: "••••567" } : url.endsWith("/submit") ? { signed: true, allSigned: false } : signing } } }),
} }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))
import LeaseSigningPanel from "./LeaseSigningPanel"
import PropertySignPage from "./PropertySignPage"

const wrap = (ui: React.ReactElement, path = "/") => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter></QueryClientProvider>)
afterEach(() => { cleanup(); posts.length = 0 })
beforeEach(() => {
  HTMLCanvasElement.prototype.getContext = vi.fn(() => ({ beginPath: vi.fn(), moveTo: vi.fn(), lineTo: vi.fn(), stroke: vi.fn(), clearRect: vi.fn() })) as never
  HTMLCanvasElement.prototype.toDataURL = vi.fn(() => "data:image/png;base64,AAAA")
})

const doc = { id: "d1", version: 1, kind: "LEASE", status: "SENT", title: "Lease agreement", contentHash: "a".repeat(64), executedAt: null, executedPdfHash: null, amendmentNote: null, createdAt: "2026-12-20T08:00:00Z" }

describe("lease signing panel", () => {
  it("shows who has signed and offers resend while out for signing", async () => {
    signing = { current: doc, versions: [doc], events: [{ event: "INVITED", detail: "LANDLORD", signer: "LANDLORD", at: "2026-12-20T08:01:00Z" }], termsReady: true, ownerReady: true,
      signers: [{ role: "LANDLORD", name: "Mr Owner", email: "o@x.co.za", phone: "••••567", status: "SIGNED", invitedAt: null, signedAt: "2026-12-20T09:00:00Z" }, { role: "TENANT", name: "Thandi", email: "t@x.co.za", phone: "••••111", status: "PENDING", invitedAt: null, signedAt: null }] }
    wrap(<LeaseSigningPanel leaseId="l1" status="PENDING_SIGNATURES" />)
    await waitFor(() => expect(screen.getByText("Out for signing")).toBeTruthy())
    expect(screen.getByText("Mr Owner")).toBeTruthy()
    expect(screen.getByText("Resend link")).toBeTruthy()
    fireEvent.click(screen.getByText("Resend link"))
    await waitFor(() => expect(posts.some(p => p.url.endsWith("/signing/invite"))).toBe(true))
  })
  it("warns when the lease terms or the owner are missing and blocks preparing", async () => {
    signing = { current: null, versions: [], events: [], signers: [], termsReady: false, ownerReady: false }
    wrap(<LeaseSigningPanel leaseId="l1" status="DRAFT" />)
    await waitFor(() => expect(screen.getByText(/lease terms are not set yet/)).toBeTruthy())
    expect(screen.getByText(/no owner/)).toBeTruthy()
    expect((screen.getByText("Prepare lease document") as HTMLButtonElement).disabled).toBe(true)
  })
  it("a signed lease can only be changed by an amendment, and it needs a note", async () => {
    signing = { current: { ...doc, status: "EXECUTED", executedPdfHash: "b".repeat(64) }, versions: [], events: [], signers: [], termsReady: true, ownerReady: true }
    wrap(<LeaseSigningPanel leaseId="l1" status="ACTIVE" />)
    await waitFor(() => expect(screen.getByText("Download signed lease")).toBeTruthy())
    const btn = screen.getByText("Prepare amendment") as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What changes"), { target: { value: "Rent up from January" } })
    expect(btn.disabled).toBe(false)
  })
})

describe("public signing page", () => {
  const view = { role: "TENANT", signerName: "Thandi Nkosi", unitLabel: "Oak / 4B", title: "Lease agreement", version: 1, kind: "LEASE", number: "L-1-v1", amendmentNote: null,
    terms: [{ label: "Monthly rent", value: "R 8 500.00" }], clauses: "1. Pay on the 1st.", contentHash: "c".repeat(64), phoneMasked: "••••567", status: "INVITED" }
  const page = () => wrap(<Routes><Route path="/sign/property/:token" element={<PropertySignPage />} /></Routes>, "/sign/property/abc123abc123abc123abc123")

  it("won't let you sign until you have a code, a signature and have agreed", async () => {
    linkView = view
    page()
    await waitFor(() => expect(screen.getByText("Lease agreement")).toBeTruthy())
    expect(screen.getByText("R 8 500.00")).toBeTruthy()
    const sign = screen.getByText("Sign the lease") as HTMLButtonElement
    expect(sign.disabled).toBe(true)
    fireEvent.click(screen.getByText("Send me a code by SMS"))
    const code = await screen.findByLabelText("Code")
    fireEvent.change(code, { target: { value: "123456" } })
    const canvas = screen.getByLabelText("Signature box")
    fireEvent.pointerDown(canvas, { clientX: 10, clientY: 10, pointerId: 1 }); fireEvent.pointerMove(canvas, { clientX: 60, clientY: 40 }); fireEvent.pointerUp(canvas)
    expect(sign.disabled).toBe(true)
    fireEvent.click(screen.getByRole("checkbox"))
    expect(sign.disabled).toBe(false)
    fireEvent.click(sign)
    await waitFor(() => expect(screen.getByText(/you have signed/)).toBeTruthy())
    const sent = posts.find(p => p.url.endsWith("/submit"))!.body as Record<string, unknown>
    expect(sent.otp).toBe("123456"); expect(sent.agreed).toBe(true); expect(String(sent.signature)).toContain("data:image/png")
  })
  it("shows a clear message for a dead link", async () => {
    linkView = "bad"
    page()
    await waitFor(() => expect(screen.getByText("This link does not work")).toBeTruthy())
  })
})
