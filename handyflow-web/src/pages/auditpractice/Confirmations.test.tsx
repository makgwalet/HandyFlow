// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ConfirmationSection } from "./EngagementConfirmations"
import { replyProblem, sendProblem } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/confirmations"
const conf = (o: any = {}) => ({ id: "c1", ref: "CONF-001", type: "BANK", partyName: "First Bank", accountRef: null, currency: "ZAR", bookAmount: 1000, status: "DRAFT", sentOn: null, dueOn: null, overdue: false, repliedOn: null, replyAmount: null, difference: null, differenceNote: null, alternativeNote: null, cancelReason: null, ...o })
const ov = (items: any[], s: any = {}) => ({ items, summary: { total: items.length, sent: 0, replied: 0, outstanding: 0, overdue: 0, noReply: 0, withDifference: 0, ...s } })
function wire(o: any) { api.get.mockImplementation(() => ok(o)); api.post.mockResolvedValue({ data: {} }) }

describe("confirmation helpers", () => {
  it("needs the explanation when the reply differs from the books", () => {
    expect(replyProblem(1000, "900", "2026-12-05", "")).toMatch(/explanation/)
    expect(replyProblem(1000, "900", "2026-12-05", "Cheque in transit")).toBeNull()
    expect(replyProblem(1000, "1000.00", "2026-12-05", "")).toBeNull()
    expect(replyProblem(1000, "", "2026-12-05", "")).toMatch(/amount/)
    expect(replyProblem(null, "", "2026-12-05", "")).toBeNull()
    expect(replyProblem(null, "", "", "")).toMatch(/date/)
    expect(sendProblem("", "")).toMatch(/date it was sent/)
    expect(sendProblem("2026-12-05", "2026-12-01")).toMatch(/before the date sent/)
  })
})

describe("ConfirmationSection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("adds a confirmation with the amount per the books", async () => {
    wire(ov([]))
    wrap(<ConfirmationSection id="e1" status="FIELDWORK" manage />)
    await screen.findByText("No confirmations yet.")
    fireEvent.change(screen.getByLabelText("Confirming party"), { target: { value: "First Bank" } })
    fireEvent.change(screen.getByLabelText("Amount per books"), { target: { value: "1000" } })
    fireEvent.click(screen.getByText("Add confirmation"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { type: "BANK", partyName: "First Bank", accountRef: null, bookAmount: 1000 }))
  })

  it("records a confirmation as sent", async () => {
    wire(ov([conf()]))
    wrap(<ConfirmationSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Record sent CONF-001"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date sent"), { target: { value: "2026-12-01" } })
    fireEvent.change(screen.getByLabelText("Reply by"), { target: { value: "2026-12-15" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/send`, { sentOn: "2026-12-01", dueOn: "2026-12-15", sentDirect: true }))
  })

  it("will not save a differing reply without the explanation", async () => {
    wire(ov([conf({ status: "SENT", sentOn: "2026-12-01" })], { outstanding: 1 }))
    wrap(<ConfirmationSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("Record reply CONF-001"))
    fireEvent.change(screen.getByLabelText("Date replied"), { target: { value: "2026-12-05" } })
    fireEvent.change(screen.getByLabelText("Amount confirmed"), { target: { value: "900" } })
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Explanation of difference"), { target: { value: "Cheque in transit" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/c1/reply`, { repliedOn: "2026-12-05", replyAmount: 900, replyDirect: true, differenceNote: "Cheque in transit" }))
  })

  it("shows overdue, the difference and the summary, and offers no actions on a replied one", async () => {
    wire(ov([conf({ id: "c1", status: "SENT", overdue: true, dueOn: "2026-12-01" }), conf({ id: "c2", ref: "CONF-002", status: "REPLIED", replyAmount: 900, difference: -100, differenceNote: "In transit" })], { outstanding: 1, overdue: 1, replied: 1, withDifference: 1 }))
    wrap(<ConfirmationSection id="e1" status="FIELDWORK" manage />)
    expect(await screen.findByText(/1 outstanding, 1 overdue, 1 replied, 1 with a difference/)).toBeTruthy()
    expect(screen.getByText(/Overdue/)).toBeTruthy()
    expect(screen.getByText(/Difference -100,00|Difference -100\.00|Difference −100/)).toBeTruthy()
    expect(screen.queryByText("Record reply CONF-002")).toBeNull()
    expect(screen.getByText("No reply CONF-001")).toBeTruthy()
  })

  it("needs alternative procedures for no reply, and shows a server refusal", async () => {
    wire(ov([conf({ status: "SENT", sentOn: "2026-12-01" })], { outstanding: 1 }))
    wrap(<ConfirmationSection id="e1" status="FIELDWORK" manage />)
    fireEvent.click(await screen.findByText("No reply CONF-001"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Alternative procedures"), { target: { value: "Inspected receipts" } })
    api.post.mockRejectedValue({ response: { data: { message: "Only a confirmation that has been sent can be marked as not replied" } } })
    fireEvent.click(screen.getByText("Save"))
    expect(await screen.findByText(/Only a confirmation that has been sent/)).toBeTruthy()
  })

  it("is read-only when completed or without manage rights", async () => {
    wire(ov([conf()]))
    wrap(<ConfirmationSection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/CONF-001/)
    expect(screen.queryByText("Record sent CONF-001")).toBeNull()
    expect(screen.queryByLabelText("Confirming party")).toBeNull()
    cleanup()
    wrap(<ConfirmationSection id="e1" status="FIELDWORK" manage={false} />)
    await screen.findByText(/CONF-001/)
    expect(screen.queryByText("Cancel CONF-001")).toBeNull()
  })
})
