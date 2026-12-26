import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { readFileSync } from "node:fs"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn(); const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a) } }))
const perms: Record<string, boolean> = {}
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => !!perms[p] }))
vi.mock("../../store/auth.store", () => ({ useAuthStore: (sel: any) => sel({ user: { userId: "me" } }) }))
import CreditNoteRequestsPanel from "./CreditNoteRequestsPanel"
import { canDecide, canWithdraw, pendingCount, requestStatusLabel, turnDownProblem, REQUEST_NOTE, type CreditNoteRequest } from "./accountView"

const req = (o: Partial<CreditNoteRequest> = {}): CreditNoteRequest => ({ id: "r1", patientId: "p1", patientName: "Sipho Dlamini", claimId: "k1", amount: 40, reason: "Billed twice", requestedBy: "other",
  requestedAt: "2026-12-26T08:00:00Z", status: "PENDING", ...o })
const show = (patientId?: string) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><CreditNoteRequestsPanel patientId={patientId} /></QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { get.mockReset(); post.mockReset(); for (const k of Object.keys(perms)) delete perms[k]; get.mockResolvedValue({ data: { data: [req()] } }) })

describe("request rules", () => {
  it("only another person can decide, and only the asker can take it back", () => {
    expect(canDecide(req(), "me", true)).toBe(true)
    expect(canDecide(req({ requestedBy: "me" }), "me", true)).toBe(false)
    expect(canDecide(req(), "me", false)).toBe(false)
    expect(canDecide(req(), null, true)).toBe(false)
    expect(canDecide(req({ status: "APPROVED" }), "me", true)).toBe(false)
    expect(canWithdraw(req({ requestedBy: "me" }), "me", true)).toBe(true)
    expect(canWithdraw(req(), "me", true)).toBe(false)
    expect(canWithdraw(req({ requestedBy: "me" }), "me", false)).toBe(false)
    expect(canWithdraw(req({ requestedBy: "me", status: "REJECTED" }), "me", true)).toBe(false)
  })
  it("words the states and counts the waiting ones", () => {
    expect(requestStatusLabel(req())).toBe("Waiting for a second person")
    expect(requestStatusLabel(req({ status: "APPROVED", creditNoteLabel: "PCN-000007" }))).toBe("Approved · PCN-000007")
    expect(requestStatusLabel(req({ status: "REJECTED" }))).toBe("Turned down")
    expect(requestStatusLabel(req({ status: "WITHDRAWN" }))).toBe("Taken back")
    expect(pendingCount([req(), req({ status: "APPROVED" }), req()])).toBe(2)
    expect(turnDownProblem("short")).toMatch(/at least 10/)
    expect(turnDownProblem("x".repeat(501))).toMatch(/at most 500/)
    expect(turnDownProblem("Amount does not match")).toBeNull()
    expect(REQUEST_NOTE).toMatch(/second person approves/)
    expect(REQUEST_NOTE).toMatch(/not printed/)
  })
})

describe("credit note requests panel", () => {
  it("shows nothing and asks for nothing without either right", async () => {
    show("p1")
    await new Promise(r => setTimeout(r, 30))
    expect(get).not.toHaveBeenCalled()
    expect(screen.queryByText(/Credit note requests/)).toBeNull()
  })
  it("asks for one patient's requests, or the waiting ones of the whole practice", async () => {
    perms.CLINIC_CREDIT_NOTE_APPROVE = true
    show("p1"); await screen.findByText(/Credit note requests/)
    expect(get).toHaveBeenCalledWith("/api/v1/clinic/billing/credit-note-requests?patientId=p1&")
    cleanup(); get.mockClear(); show(); await screen.findByText(/Credit note requests/)
    expect(get).toHaveBeenCalledWith("/api/v1/clinic/billing/credit-note-requests?status=PENDING")
    expect(screen.getByText(/Sipho Dlamini/)).toBeTruthy()
    expect(screen.getByText(/1 waiting/)).toBeTruthy()
  })
  it("lets an approver approve someone else's request", async () => {
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; post.mockResolvedValue({ data: {} }); show("p1")
    fireEvent.click(await screen.findByRole("button", { name: /Approve the credit note request/ }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/credit-note-requests/r1/approve", {}))
  })
  it("offers no Approve or Turn down on your own request, only Take back, and none of them without the right", async () => {
    get.mockResolvedValue({ data: { data: [req({ requestedBy: "me" })] } })
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; perms.CLINIC_CREDIT_NOTE_ISSUE = true; post.mockResolvedValue({ data: {} }); show("p1")
    fireEvent.click(await screen.findByRole("button", { name: /Take back the credit note request/ }))
    expect(screen.queryByRole("button", { name: /Approve the credit note request/ })).toBeNull()
    expect(screen.queryByRole("button", { name: /Turn down the credit note request/ })).toBeNull()
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/credit-note-requests/r1/withdraw", {}))
    cleanup(); delete perms.CLINIC_CREDIT_NOTE_APPROVE; get.mockResolvedValue({ data: { data: [req()] } }); show("p1")
    await screen.findByText(/Waiting for a second person/)
    expect(screen.queryByRole("button", { name: /Approve the credit note request/ })).toBeNull()
    expect(screen.queryByRole("button", { name: /Take back the credit note request/ })).toBeNull()
  })
  it("turns a request down only with a real reason, and sends it trimmed", async () => {
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; post.mockResolvedValue({ data: {} }); show("p1")
    fireEvent.click(await screen.findByRole("button", { name: /Turn down the credit note request/ }))
    const save = screen.getAllByRole("button", { name: "Turn down" }).pop() as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Why (not printed)"), { target: { value: "  Visit was billed correctly  " } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/clinic/billing/credit-note-requests/r1/reject", { note: "Visit was billed correctly" }))
  })
  it("shows the server's refusal when approving", async () => {
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; post.mockRejectedValue({ response: { data: { message: "This visit has nothing left to credit." } } }); show("p1")
    fireEvent.click(await screen.findByRole("button", { name: /Approve the credit note request/ }))
    expect((await screen.findByRole("alert")).textContent).toBe("This visit has nothing left to credit.")
  })
  it("shows why a request was turned down and the number of an approved one", async () => {
    get.mockResolvedValue({ data: { data: [req({ status: "REJECTED", decisionNote: "Visit was billed correctly" }), req({ id: "r2", status: "APPROVED", creditNoteLabel: "PCN-000007" })] } })
    perms.CLINIC_CREDIT_NOTE_ISSUE = true; show("p1")
    expect(await screen.findByText(/Turned down: Visit was billed correctly/)).toBeTruthy()
    expect(screen.getByText(/Approved · PCN-000007/)).toBeTruthy()
    expect(screen.queryByText(/waiting\)/)).toBeNull()
    expect(screen.queryByText(/Sipho Dlamini/)).toBeNull()
  })
  it("counts only the waiting ones in the heading", async () => {
    get.mockResolvedValue({ data: { data: [req(), req({ id: "r2", status: "APPROVED" }), req({ id: "r3", status: "WITHDRAWN" })] } })
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; show("p1")
    expect(await screen.findByText(/\(1 waiting\)/)).toBeTruthy()
  })
  it("keeps the turn-down note to 500 characters", async () => {
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; show("p1")
    fireEvent.click(await screen.findByRole("button", { name: /Turn down the credit note request/ }))
    expect((screen.getByLabelText("Why (not printed)") as HTMLTextAreaElement).maxLength).toBe(500)
  })
  it("refreshes the credit note list and the account after an approval", async () => {
    perms.CLINIC_CREDIT_NOTE_APPROVE = true; post.mockResolvedValue({ data: {} })
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    let notes = 0, account = 0
    client.getQueryCache().subscribe(() => {})
    render(<QueryClientProvider client={client}><CreditNoteRequestsPanel patientId="p1" /></QueryClientProvider>)
    await client.fetchQuery({ queryKey: ["pf-credit-notes", "p1"], queryFn: async () => ++notes })
    await client.fetchQuery({ queryKey: ["pf-account", "p1"], queryFn: async () => ++account })
    fireEvent.click(await screen.findByRole("button", { name: /Approve the credit note request/ }))
    await waitFor(() => expect(client.getQueryState(["pf-credit-notes", "p1"])?.isInvalidated).toBe(true))
    expect(client.getQueryState(["pf-account", "p1"])?.isInvalidated).toBe(true)
  })
  it("shows the whole-practice list on Billing only to people who can approve", () => {
    const src = readFileSync("src/pages/clinic/BillingTab.tsx", "utf8")
    expect(src.includes('const mayApproveCreditNotes = usePermission("CLINIC_CREDIT_NOTE_APPROVE")')).toBe(true)
    expect(src.includes("{mayApproveCreditNotes && <CreditNoteRequestsPanel />}")).toBe(true)
  })
})
