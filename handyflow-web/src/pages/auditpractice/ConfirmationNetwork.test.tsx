// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { ConfirmationNetwork } from "./ConfirmationNetwork"
import ConfirmationAnswerPage from "../confirmation-public/ConfirmationAnswerPage"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const L = "/api/v1/audit-practice/engagements/e1/confirmation-links"
const net = (links: any[], responses: any[]) => ({ links, responses })
const resp = (o: any = {}) => ({ id: "r1", confirmationId: "c1", agrees: false, amount: 900, responderName: "Thandi", responderRole: "Accountant", comment: "Cheque in transit", receivedAt: "2026-12-10T09:00:00Z", reviewStatus: "PENDING", reviewNote: null, ...o })
const ui = (p: any = {}) => <ConfirmationNetwork engagementId="e1" confId="c1" reference="CONF-001" status="SENT" bookAmount={1000} currency="ZAR" open manage {...p} />

describe("ConfirmationNetwork (firm)", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(cleanup)

  it("makes a link, shows it once, and can ask for the books amount to be shown", async () => {
    api.get.mockImplementation(() => ok(net([], [])))
    api.post.mockResolvedValue({ data: { data: { link: { id: "l1" }, url: "https://app/confirm/abc" } } })
    wrap(ui())
    fireEvent.click(await screen.findByRole("button", { name: "Make a link for CONF-001" }))
    fireEvent.click(screen.getByLabelText(/Show the books amount/))
    fireEvent.change(screen.getByLabelText("Days the link stays open"), { target: { value: "14" } })
    fireEvent.click(screen.getByRole("button", { name: "Make link" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${L}/c1`, { days: 14, showAmount: true, email: null }))
    expect(((await screen.findByLabelText("Link for CONF-001")) as HTMLInputElement).value).toBe("https://app/confirm/abc")
  })

  it("can email the link and says so, while still showing it", async () => {
    api.get.mockImplementation(() => ok(net([], [])))
    api.post.mockResolvedValue({ data: { data: { link: { id: "l1" }, url: "https://app/confirm/abc", emailQueued: true } } })
    wrap(ui())
    fireEvent.click(await screen.findByRole("button", { name: "Make a link for CONF-001" }))
    fireEvent.change(screen.getByLabelText("Email the link to"), { target: { value: " thandi@bank.co.za " } })
    fireEvent.click(screen.getByRole("button", { name: "Make link" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${L}/c1`, { days: null, showAmount: false, email: "thandi@bank.co.za" }))
    await screen.findByText(/email with the link has been queued/)
    expect(((await screen.findByLabelText("Link for CONF-001")) as HTMLInputElement).value).toBe("https://app/confirm/abc")
  })

  it("offers no link for a draft, and no controls without manage rights", async () => {
    api.get.mockImplementation(() => ok(net([], [])))
    wrap(ui({ status: "DRAFT" }))
    await waitFor(() => expect(api.get).toHaveBeenCalled())
    expect(screen.queryByRole("button", { name: /Make a link/ })).toBeNull()
    cleanup()
    api.get.mockImplementation(() => ok(net([], [resp()])))
    wrap(ui({ manage: false }))
    await screen.findByText(/Answer from Thandi/)
    expect(screen.queryByRole("button", { name: /Accept answer/ })).toBeNull()
    expect(screen.getByText("Waiting for review.")).toBeTruthy()
  })

  it("accepts an answer, and needs a reason to set one aside", async () => {
    api.get.mockImplementation(() => ok(net([], [resp()])))
    api.post.mockResolvedValue({ data: {} })
    wrap(ui())
    fireEvent.click(await screen.findByRole("button", { name: "Set answer aside for CONF-001" }))
    const go = screen.getByRole("button", { name: "Confirm: set aside" }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Review note"), { target: { value: "Not from the bank" } })
    fireEvent.click(go)
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${L}/c1/responses/r1`, { action: "dismiss", note: "Not from the bank" }))
    fireEvent.click(await screen.findByRole("button", { name: "Accept answer for CONF-001" }))
    fireEvent.click(screen.getByRole("button", { name: "Confirm: accept" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${L}/c1/responses/r1`, { action: "accept", note: null }))
  })

  it("hides the controls for an answer already reviewed", async () => {
    api.get.mockImplementation(() => ok(net([], [resp({ reviewStatus: "ACCEPTED" })])))
    wrap(ui())
    await screen.findByText(/Accepted into the register/)
    expect(screen.queryByRole("button", { name: /Accept answer/ })).toBeNull()
  })
})

describe("ConfirmationAnswerPage (other party)", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(cleanup)
  const tok = "A".repeat(43)
  const page = () => wrap(<MemoryRouter initialEntries={[`/confirm/${tok}`]}><Routes><Route path="/confirm/:token" element={<ConfirmationAnswerPage />} /></Routes></MemoryRouter>)
  const view = (o: any = {}) => ({ firmName: "Smit & Co", clientName: "Zeta", type: "BANK", partyName: "First Bank", accountRef: "123", currency: "ZAR", amount: null, amountShown: false, ...o })

  it("asks for the amount when none is shown, and posts the answer once", async () => {
    api.get.mockImplementation(() => ok(view()))
    api.post.mockResolvedValue({ data: {} })
    page()
    await screen.findByText(/Audit confirmation request/)
    const send = screen.getByRole("button", { name: "Send my answer" }) as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.click(screen.getByLabelText("Yes"))
    fireEvent.change(screen.getByLabelText("Your name"), { target: { value: "Thandi" } })
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Amount according to your records/), { target: { value: "950.50" } })
    expect(send.disabled).toBe(false)
    fireEvent.click(send)
    await screen.findByText("Thank you")
    expect(api.post).toHaveBeenCalledWith(`/api/v1/audit-practice/public/confirmations/${tok}`, { agrees: true, amount: 950.5, name: "Thandi", role: null, comment: null })
  })

  it("shows the amount when the firm chose to, and a difference needs a reason", async () => {
    api.get.mockImplementation(() => ok(view({ amount: 1000, amountShown: true })))
    page()
    await screen.findByText(/1\s?000,00|1,000.00|1 000.00/)
    fireEvent.click(screen.getByLabelText(/No, it differs/))
    fireEvent.change(screen.getByLabelText("Your name"), { target: { value: "T" } })
    fireEvent.change(screen.getByLabelText(/Amount according to your records/), { target: { value: "900" } })
    expect((screen.getByRole("button", { name: "Send my answer" }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Comment/), { target: { value: "Cheque in transit" } })
    expect((screen.getByRole("button", { name: "Send my answer" }) as HTMLButtonElement).disabled).toBe(false)
  })

  it("says the link is closed when it cannot be opened", async () => {
    api.get.mockRejectedValue({ response: { status: 404 } })
    page()
    await screen.findByText("This link is no longer open")
  })
})
