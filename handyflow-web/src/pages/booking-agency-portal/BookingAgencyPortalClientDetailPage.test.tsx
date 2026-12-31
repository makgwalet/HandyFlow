import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { BookingAgencyPortalClientDetailPage } from "./BookingAgencyPortalClientDetailPage"
import { bookingAgencyPortalApi } from "../../api/bookingAgencyPortal.api"

vi.mock("../../api/bookingAgencyPortal.api", () => ({
  bookingAgencyPortalApi: { getMyClients: vi.fn(), getMyDiary: vi.fn(), getMyInvoices: vi.fn(), getMyActivity: vi.fn(), getMyWaiting: vi.fn(), getMyInteractionSummary: vi.fn(), getMyMessages: vi.fn(), getMyRulebook: vi.fn(), approveRulebook: vi.fn(), askRulebookChanges: vi.fn(), getMyUnreadMessages: vi.fn(), markMessageRead: vi.fn(), getMyCreditNotes: vi.fn(), downloadCreditNote: vi.fn(), approveBooking: vi.fn(), declineBooking: vi.fn(), requestChange: vi.fn(), downloadInvoice: vi.fn(), downloadStatement: vi.fn() },
}))
const api = bookingAgencyPortalApi as unknown as Record<string, ReturnType<typeof vi.fn>>

const booking = { id: "b1", bookingNumber: "BK1", resourceName: "Nomsa", offeringName: "Haircut", customerName: "Thandi", customerPhone: "082 111 2222", customerEmail: null,
  startDatetime: "2026-12-14T10:00:00", endDatetime: "2026-12-14T10:30:00", status: "CONFIRMED", notes: null, cancelReason: null }
const invoice = { id: "i1", invoiceNumber: "INV-1", description: null, periodStart: "2026-11-01", periodEnd: "2026-11-30", invoiceDate: "2026-12-01", dueDate: "2026-12-08",
  subtotal: 100, vatAmount: 15, total: 115, amountPaid: 0, balance: 115, status: "OVERDUE" }

function show() {
  return render(<QueryClientProvider client={new QueryClient()}><MemoryRouter initialEntries={["/booking-agency/portal/clients/c1"]}><Routes><Route path="/booking-agency/portal/clients/:clientId" element={<BookingAgencyPortalClientDetailPage />} /></Routes></MemoryRouter></QueryClientProvider>)
}

describe("booking agency client portal", () => {
  beforeEach(() => {
    vi.clearAllMocks(); vi.useFakeTimers({ toFake: ["Date"] }); vi.setSystemTime(new Date(2026, 11, 14, 8, 0))
    api.getMyClients.mockResolvedValue([{ clientId: "c1", tradingName: "Glow Salon" }])
    api.getMyDiary.mockResolvedValue([booking])
    api.getMyInvoices.mockResolvedValue([invoice])
    api.getMyWaiting.mockResolvedValue([])
    api.getMyMessages.mockResolvedValue([])
    api.getMyRulebook.mockResolvedValue({ approved: null, open: null, history: [] })
    api.getMyInteractionSummary.mockResolvedValue({ month: "2026-12", total: 0, totalMinutes: 0, byOutcome: {}, byChannel: {} })
    api.getMyUnreadMessages.mockResolvedValue(0)
    api.getMyCreditNotes.mockResolvedValue([])
    api.getMyActivity.mockResolvedValue({ total: 10, confirmed: 1, completed: 6, cancelled: 2, noShow: 1, noShowRatePercent: 14, byService: [{ name: "Haircut", count: 7 }], byStaff: [{ name: "Nomsa", count: 5 }], byWeekday: [4, 3, 0, 0, 0, 0, 0], busiestHour: 10 })
  })
  afterEach(() => { cleanup(); vi.useRealTimers() })

  it("opens on today's diary with the customer details", async () => {
    show()
    expect(await screen.findByText("Thandi · 082 111 2222")).toBeTruthy()
    expect(screen.getByText("Today")).toBeTruthy()
    expect(api.getMyDiary).toHaveBeenCalledWith("c1", "2026-12-14", "2026-12-14")
  })

  it("moves to the next day", async () => {
    show()
    await screen.findByText("Thandi · 082 111 2222")
    fireEvent.click(screen.getByLabelText("Next"))
    await waitFor(() => expect(api.getMyDiary).toHaveBeenCalledWith("c1", "2026-12-15", "2026-12-15"))
  })

  it("lists the invoices from the plain list the server sends, with what is owing and a PDF", async () => {
    show()
    fireEvent.click(await screen.findByText("Invoices"))
    expect(await screen.findByText("INV-1")).toBeTruthy()
    expect(screen.getByText("Owing now")).toBeTruthy()
    expect(screen.getByText("6 days overdue", { exact: false })).toBeTruthy()
    fireEvent.click(screen.getByLabelText("Download PDF for INV-1"))
    await waitFor(() => expect(api.downloadInvoice).toHaveBeenCalledWith("i1", "INV-1"))
  })

  it("lists credit notes under the invoices and downloads one", async () => {
    api.getMyCreditNotes.mockResolvedValue([{ id: "cn1", invoiceId: "i1", invoiceNumber: "INV-1", creditNumber: "BAC00001", issueDate: "2026-12-10", reason: "Goodwill", total: 50 }])
    show()
    fireEvent.click(await screen.findByText("Invoices"))
    expect(await screen.findByText("BAC00001", { exact: false })).toBeTruthy()
    expect(screen.getByText("against INV-1", { exact: false })).toBeTruthy()
    fireEvent.click(screen.getByLabelText("Download PDF for BAC00001"))
    await waitFor(() => expect(api.downloadCreditNote).toHaveBeenCalledWith("cn1", "BAC00001"))
  })

  it("shows unread messages on the tab and marks one as read", async () => {
    const m = { id: "m1", callerName: "Thandi", callerPhone: "082 555 1234", callerEmail: null, body: "Please call me back.", urgency: "URGENT", status: "NEW", takenAt: "2026-12-14T07:00:00Z", readAt: null }
    api.getMyMessages.mockResolvedValue([m])
    api.getMyUnreadMessages.mockResolvedValue(1)
    api.markMessageRead.mockResolvedValue({ ...m, status: "READ" })
    show()
    fireEvent.click(await screen.findByText("Messages (1)"))
    expect(await screen.findByText("Please call me back.")).toBeTruthy()
    expect(screen.getByText("Urgent")).toBeTruthy()
    api.getMyMessages.mockResolvedValue([{ ...m, status: "READ" }])
    api.getMyUnreadMessages.mockResolvedValue(0)
    fireEvent.click(screen.getByRole("button", { name: "Mark as read" }))
    await waitFor(() => expect(api.markMessageRead).toHaveBeenCalledWith("c1", "m1"))
    await waitFor(() => expect(screen.queryByRole("button", { name: "Mark as read" })).toBeNull())
    expect(await screen.findByText("Messages")).toBeTruthy()
  })

  const rb = { id: "r2", clientId: "c1", version: 2, status: "SENT", greeting: "Good day, Glow Salon.", closing: "Thank you for calling.", bookingRules: "Colour needs 2 hours.",
    faqs: [{ question: "Do you take walk-ins?", answer: "Yes, if there is space." }], contacts: [{ name: "Thandi", role: "Owner", phone: "0825551234", email: "", when: "Urgent only" }],
    decidedAt: null, decidedBy: null, decidedVia: null, decisionNote: null }

  it("shows a rulebook waiting for approval and approves it", async () => {
    api.getMyRulebook.mockResolvedValue({ approved: null, open: rb, history: [] })
    api.approveRulebook.mockResolvedValue({ ...rb, status: "APPROVED" })
    show()
    fireEvent.click(await screen.findByText("How we answer (1)"))
    expect(await screen.findByText("Good day, Glow Salon.")).toBeTruthy()
    expect(screen.getByText("Do you take walk-ins?")).toBeTruthy()
    api.getMyRulebook.mockResolvedValue({ approved: { ...rb, status: "APPROVED", decidedBy: "thandi@glow.co.za", decidedAt: "2026-12-14T09:00:00Z" }, open: null, history: [] })
    fireEvent.click(screen.getByRole("button", { name: "Approve" }))
    await waitFor(() => expect(api.approveRulebook).toHaveBeenCalledWith("c1", "r2"))
    expect(await screen.findByText(/What our team follows now \(version 2\)/)).toBeTruthy()
  })

  it("will not send a request for changes without saying what to change", async () => {
    api.getMyRulebook.mockResolvedValue({ approved: null, open: rb, history: [] })
    api.askRulebookChanges.mockResolvedValue({ ...rb, status: "CHANGES_ASKED" })
    show()
    fireEvent.click(await screen.findByText("How we answer (1)"))
    fireEvent.click(await screen.findByRole("button", { name: "Ask for changes" }))
    const send = screen.getByRole("button", { name: "Send to the agency" }) as HTMLButtonElement
    expect(send.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("What would you like changed?"), { target: { value: "Add our Saturday hours." } })
    expect(send.disabled).toBe(false)
    fireEvent.click(send)
    await waitFor(() => expect(api.askRulebookChanges).toHaveBeenCalledWith("c1", "r2", "Add our Saturday hours."))
  })

  it("says so when no rulebook has been sent yet", async () => {
    show()
    fireEvent.click(await screen.findByText("How we answer"))
    expect(await screen.findByText("Nothing to show yet")).toBeTruthy()
  })

  it("says so when there are no messages", async () => {
    show()
    fireEvent.click(await screen.findByText("Messages"))
    expect(await screen.findByText("No messages")).toBeTruthy()
  })

  it("shows what the agency handled in the monthly report, when anything was", async () => {
    api.getMyInteractionSummary.mockResolvedValue({ month: "2026-12", total: 5, totalMinutes: 18, byOutcome: { BOOKED: 3, MESSAGE_TAKEN: 2 }, byChannel: { CALL: 5 } })
    show()
    fireEvent.click(await screen.findByText("Monthly report"))
    expect(await screen.findByText("Calls and messages handled for you")).toBeTruthy()
    expect(screen.getByText("5 contacts handled, 18 minutes in all: 3 booked, 2 message taken.")).toBeTruthy()
    expect(api.getMyInteractionSummary).toHaveBeenCalledWith("c1", "2026-12")
  })

  it("shows the monthly report", async () => {
    show()
    fireEvent.click(await screen.findByText("Monthly report"))
    expect(await screen.findByText("14%")).toBeTruthy()
    expect(screen.getByText("Haircut")).toBeTruthy()
    expect(api.getMyActivity).toHaveBeenCalledWith("c1", "2026-12")
    expect(screen.getByText("Monday")).toBeTruthy()
  })

  it("says so when the diary cannot be loaded", async () => {
    api.getMyDiary.mockRejectedValue({ response: { data: { message: "This portal is not available right now" } } })
    show()
    expect(await screen.findByText("This portal is not available right now")).toBeTruthy()
  })

  describe("asking the agency to change a booking", () => {
    const later = { ...booking, startDatetime: "2026-12-14T15:00:00", endDatetime: "2026-12-14T15:30:00" }

    it("offers the button only for a confirmed booking that has not started", async () => {
      const started = { ...booking, id: "b0", customerName: "Started", startDatetime: "2026-12-14T07:00:00", endDatetime: "2026-12-14T07:30:00" }
      const cancelled = { ...later, id: "b3", customerName: "Gone", status: "CANCELLED" }
      api.getMyDiary.mockResolvedValue([started, later, cancelled])
      show()
      await screen.findByText("Started", { exact: false })
      expect(screen.getAllByText("Ask to change").length).toBe(1)
    })

    it("sends a cancel request with a message and then shows it as asked", async () => {
      api.getMyDiary.mockResolvedValue([later])
      api.requestChange.mockResolvedValue({ ...later, changeRequestType: "CANCEL" })
      show()
      fireEvent.click(await screen.findByText("Ask to change"))
      fireEvent.change(screen.getByLabelText("Message (optional)"), { target: { value: "Sick" } })
      fireEvent.click(screen.getByText("Send request"))
      await waitFor(() => expect(api.requestChange).toHaveBeenCalledWith("c1", "b1", "CANCEL", "Sick"))
      expect(await screen.findByText("You asked your agency to cancel this booking.", { exact: false })).toBeTruthy()
    })

    it("needs a wish for the new time when moving", async () => {
      api.getMyDiary.mockResolvedValue([later])
      show()
      fireEvent.click(await screen.findByText("Ask to change"))
      fireEvent.click(screen.getByLabelText("Move it"))
      fireEvent.click(screen.getByText("Send request"))
      expect(await screen.findByText("Please say when you would like it moved to.")).toBeTruthy()
      expect(api.requestChange).not.toHaveBeenCalled()
    })

    it("shows a booking already asked about without a button", async () => {
      api.getMyDiary.mockResolvedValue([{ ...later, changeRequestType: "RESCHEDULE" }])
      show()
      expect(await screen.findByText("You asked your agency to move this booking.", { exact: false })).toBeTruthy()
      expect(screen.queryByText("Ask to change")).toBeNull()
    })
  })

  describe("bookings waiting for approval", () => {
    const waiting = { ...booking, id: "w1", customerName: "Sipho", customerPhone: null, startDatetime: "2026-12-15T09:00:00", endDatetime: "2026-12-15T09:30:00", status: "PENDING" }

    it("shows nothing when nothing is waiting", async () => {
      show()
      await screen.findByText("Thandi · 082 111 2222")
      expect(screen.queryByLabelText("Waiting for your approval")).toBeNull()
    })

    it("lists waiting bookings and approves one", async () => {
      api.getMyWaiting.mockResolvedValueOnce([waiting]).mockResolvedValue([])
      api.approveBooking.mockResolvedValue({ ...waiting, status: "CONFIRMED" })
      show()
      expect(await screen.findByText("1 booking is waiting for you")).toBeTruthy()
      expect(screen.getByText("Sipho")).toBeTruthy()
      fireEvent.click(screen.getByText("Approve"))
      await waitFor(() => expect(api.approveBooking).toHaveBeenCalledWith("c1", "w1"))
      await waitFor(() => expect(screen.queryByLabelText("Waiting for your approval")).toBeNull())
    })

    it("declines with an optional reason after a second click", async () => {
      api.getMyWaiting.mockResolvedValueOnce([waiting]).mockResolvedValue([])
      api.declineBooking.mockResolvedValue({ ...waiting, status: "CANCELLED" })
      show()
      await screen.findByText("1 booking is waiting for you")
      fireEvent.click(screen.getByText("Decline"))
      expect(api.declineBooking).not.toHaveBeenCalled()
      fireEvent.change(screen.getByLabelText("Reason for declining (optional)"), { target: { value: "We are closed" } })
      fireEvent.click(screen.getByText("Confirm decline"))
      await waitFor(() => expect(api.declineBooking).toHaveBeenCalledWith("c1", "w1", "We are closed"))
    })

    it("shows the server's words when the booking was already decided", async () => {
      api.getMyWaiting.mockResolvedValue([waiting])
      api.approveBooking.mockRejectedValue({ response: { data: { message: "This booking is not waiting for approval. It may already have been decided." } } })
      show()
      await screen.findByText("1 booking is waiting for you")
      fireEvent.click(screen.getByText("Approve"))
      expect(await screen.findByText("This booking is not waiting for approval", { exact: false })).toBeTruthy()
    })
  })
})
