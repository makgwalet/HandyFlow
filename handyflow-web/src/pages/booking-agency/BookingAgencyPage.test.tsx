import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { BookingAgencyPage } from "./BookingAgencyPage"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { fetchBankAccounts } from "../../api/bankAccounts"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/bookingAgency.api", () => {
  const fn = () => vi.fn()
  return {
    bookingAgencyApi: {
      getClients: fn(), getResources: fn(), getOfferings: fn(), getWeeklyHours: fn(), getDiary: fn(), getDay: fn(), getClosures: fn(), getAvailability: fn(),
      getBookings: fn(), createBooking: fn(), completeBooking: fn(), cancelBooking: fn(), markNoShow: fn(), rescheduleBooking: fn(), confirmBooking: fn(), dismissChangeRequest: fn(),
      getPrivacy: fn(), getAccessLog: fn(), saveAgreement: fn(), downloadCustomerData: fn(), removeCustomerData: fn(),
      getInteractions: fn(), getInteractionSummary: fn(), logInteraction: fn(), getMessages: fn(), getRulebook: fn(), saveRulebook: fn(), sendRulebook: fn(), withdrawRulebook: fn(), agreeRulebook: fn(), takeMessage: fn(), closeMessage: fn(), resendMessage: fn(),
      getInvoices: fn(), recordPayment: fn(), voidInvoice: fn(), getStatement: fn(), sendInvoice: fn(), generateInvoice: fn(), previewInvoice: fn(), getCreditNotes: fn(), getInvoiceLines: fn(), createCreditNote: fn(), downloadCreditNotePdf: fn(), downloadInvoicePdf: fn(), downloadStatementPdf: fn(), emailStatement: fn(), emailCreditNote: fn(), creditOnAccount: fn(), applyCredit: fn(),
    },
  }
})
vi.mock("../../api/bankAccounts", () => ({ fetchBankAccounts: vi.fn() }))

const api = bookingAgencyApi as unknown as Record<string, ReturnType<typeof vi.fn>>

const client = { id: "c1", tradingName: "Glow Salon", businessType: "Hair salon", timezone: "Africa/Johannesburg", contactName: "Lerato", contactEmail: "lerato@glow.co.za", contactPhone: null, onboardedAt: "2026-01-01", status: "ACTIVE", notes: null, createdAt: "2026-01-01", monthlyRetainerAmount: 2500 }
const nomsa = { id: "r1", clientId: "c1", name: "Nomsa", roleDescription: "Stylist", workingHoursStart: "09:00:00", workingHoursEnd: "17:00:00", active: true }
const sipho = { id: "r2", clientId: "c1", name: "Sipho", roleDescription: null, workingHoursStart: "09:00:00", workingHoursEnd: "17:00:00", active: true }
const cut = { id: "o1", clientId: "c1", name: "Haircut", durationMinutes: 30, bufferMinutes: 0, price: 150, active: true }
const booking = { id: "b1", bookingNumber: "BK-1", clientId: "c1", resourceId: "r1", resourceName: "Nomsa", offeringId: "o1", offeringName: "Haircut", customerName: "Thandi", customerPhone: "082 111 2222", customerEmail: null,
  startDatetime: "2026-12-14T10:00:00", endDatetime: "2026-12-14T10:30:00", status: "CONFIRMED", notes: null }

/** The booking drawn in the grid. (The same name also appears in the "Next:" line above it.) */
const gridBlock = async (container: HTMLElement) => waitFor(() => {
  const el = container.querySelector(".ba-block")
  expect(el).toBeTruthy()
  return el as HTMLElement
})

/** Signs in with exactly these permissions. */
function signInAs(...permissions: string[]) {
  useAuthStore.setState({ user: { permissions } as never, isAuthenticated: true })
}

function setup(opts: { offerings?: unknown[]; diary?: unknown[]; tab?: string; creditOnAccount?: number; messages?: unknown[]; rulebook?: unknown; interactions?: unknown[]; summary?: unknown } = {}) {
  api.getMessages.mockResolvedValue(opts.messages ?? [])
  api.getRulebook.mockResolvedValue(opts.rulebook ?? { approved: null, open: null, history: [] })
  api.getInteractions.mockResolvedValue(opts.interactions ?? [])
  api.getInteractionSummary.mockResolvedValue(opts.summary ?? { month: "2026-12", total: 0, totalMinutes: 0, byOutcome: {}, byChannel: {} })
  api.creditOnAccount.mockResolvedValue({ clientId: "c1", available: opts.creditOnAccount ?? 0 })
  api.getClients.mockResolvedValue({ content: [client], totalElements: 1, totalPages: 1, number: 0 })
  api.getResources.mockResolvedValue([nomsa, sipho])
  api.getOfferings.mockResolvedValue(opts.offerings ?? [cut])
  api.getWeeklyHours.mockImplementation((id: string) => Promise.resolve({ resourceId: id, custom: false, days: [] }))
  api.getDiary.mockResolvedValue(opts.diary ?? [booking])
  api.getDay.mockResolvedValue([])
  api.getClosures.mockResolvedValue([])
  api.getBookings.mockResolvedValue({ content: [booking], totalElements: 1, totalPages: 1, number: 0 })
  api.getAvailability.mockResolvedValue({ clientId: "c1", offeringId: "o1", date: "2026-12-14", durationMinutes: 30, bufferMinutes: 0,
    resources: [{ resourceId: "r1", resourceName: "Nomsa", starts: ["09:00:00", "09:30:00", "10:30:00"] }, { resourceId: "r2", resourceName: "Sipho", starts: ["09:00:00"] }] })
  api.createBooking.mockResolvedValue({ ...booking, id: "b2", customerName: "Zanele", startDatetime: "2026-12-14T09:00:00", endDatetime: "2026-12-14T09:30:00" })
  api.completeBooking.mockResolvedValue({ ...booking, status: "COMPLETED" })
  return render(<MemoryRouter initialEntries={[`/booking-agency?client=c1&tab=${opts.tab ?? "diary"}`]}><BookingAgencyPage /></MemoryRouter>)
}

describe("booking agency screens", () => {
  beforeEach(() => { vi.clearAllMocks(); signInAs("BOOKINGAGENCY_READ", "BOOKINGAGENCY_ADMIN"); vi.useFakeTimers({ toFake: ["Date"] }); vi.setSystemTime(new Date(2026, 11, 14, 8, 0)) })
  afterEach(() => { cleanup(); vi.useRealTimers() })

  it("shows the day's bookings in the diary grid, one column per person", async () => {
    const { container } = setup()
    expect((await gridBlock(container)).textContent).toContain("10:00 Thandi")
    expect(screen.getByText("Nomsa")).toBeTruthy()
    expect(screen.getByText("Sipho")).toBeTruthy()
    expect(container.querySelector(".ba-summary")?.textContent).toContain("1 booking")
  })

  it("opens the booking panel on a click and completes it", async () => {
    const { container } = setup()
    fireEvent.click(await gridBlock(container))
    expect(await screen.findByText("BK-1")).toBeTruthy()
    fireEvent.click(screen.getByText("Complete"))
    await waitFor(() => expect(api.completeBooking).toHaveBeenCalledWith("b1"))
  })

  it("books from a click on free space, with the time and person already chosen", async () => {
    const { container } = setup()
    await gridBlock(container)
    const columns = container.querySelectorAll(".ba-col")
    expect(columns.length).toBe(2)
    fireEvent.click(columns[0], { clientY: 0 })
    const confirm = (await screen.findByText("Confirm booking")) as HTMLButtonElement
    await waitFor(() => expect(api.getAvailability).toHaveBeenCalled())
    fireEvent.change(screen.getAllByRole("textbox")[0], { target: { value: "Zanele" } })
    await waitFor(() => expect((screen.getByText("Confirm booking") as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(confirm)
    await waitFor(() => expect(api.createBooking).toHaveBeenCalled())
    const [clientId, body] = api.createBooking.mock.calls[0]
    expect(clientId).toBe("c1")
    expect(body.resourceId).toBe("r1")
    expect(body.startDatetime).toBe("2026-12-14T09:00:00")
    expect(body.customerName).toBe("Zanele")
  })

  it("shows a waiting booking as waiting and lets the agency confirm it for the client", async () => {
    api.confirmBooking.mockResolvedValue({ ...booking, status: "CONFIRMED" })
    vi.spyOn(window, "confirm").mockReturnValue(true)
    const { container } = setup({ diary: [{ ...booking, status: "PENDING" }] })
    fireEvent.click(await gridBlock(container))
    expect(await screen.findByText("Waiting for the client to approve", { exact: false })).toBeTruthy()
    expect(screen.queryByText("Complete")).toBeNull()
    expect(screen.queryByText("No-show")).toBeNull()
    fireEvent.click(screen.getByText("Confirm for client"))
    await waitFor(() => expect(api.confirmBooking).toHaveBeenCalledWith("b1"))
  })

  it("asks for free times that count the booking's own slot as free when moving it", async () => {
    const { container } = setup()
    fireEvent.click(await gridBlock(container))
    fireEvent.click(await screen.findByText("Reschedule"))
    await waitFor(() => expect(api.getAvailability).toHaveBeenCalledWith("c1", "o1", "2026-12-14", undefined, "b1"))
  })

  it("shows the client's request to change a booking and lets staff leave it as it is", async () => {
    api.dismissChangeRequest.mockResolvedValue({ ...booking })
    const { container } = setup({ diary: [{ ...booking, changeRequestType: "RESCHEDULE", changeRequestNote: "Friday afternoon" }] })
    fireEvent.click(await gridBlock(container))
    expect(container.querySelector(".ba-summary")?.textContent).toContain("1 asked for a change")
    expect(await screen.findByText("The client asked to move this booking.")).toBeTruthy()
    expect(screen.getByText("They would like: Friday afternoon", { exact: false })).toBeTruthy()
    fireEvent.click(screen.getByText("Leave booking as it is"))
    await waitFor(() => expect(api.dismissChangeRequest).toHaveBeenCalledWith("b1"))
  })

  it("cancels a booking with a reason from the panel", async () => {
    api.cancelBooking.mockResolvedValue({ ...booking, status: "CANCELLED" })
    const { container } = setup()
    fireEvent.click(await gridBlock(container))
    fireEvent.click(await screen.findByText("Cancel booking"))
    fireEvent.click(screen.getByText("Customer cancelled"))
    fireEvent.click(screen.getAllByText("Cancel booking").pop() as HTMLElement)
    await waitFor(() => expect(api.cancelBooking).toHaveBeenCalledWith("b1", "Customer cancelled"))
  })

  it("searches the bookings list by phone number", async () => {
    render(<MemoryRouter initialEntries={["/booking-agency?client=c1&tab=bookings"]}><BookingAgencyPage /></MemoryRouter>)
    expect(await screen.findByText("Thandi")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Search bookings"), { target: { value: "999" } })
    expect(await screen.findByText("No bookings match your search")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Search bookings"), { target: { value: "2222" } })
    expect(await screen.findByText("Thandi")).toBeTruthy()
  })

  it("shows the setup checklist while a client has no services", async () => {
    setup({ offerings: [] })
    expect(await screen.findByText(/ready for bookings/)).toBeTruthy()
    expect(screen.getByText("Add a service")).toBeTruthy()
  })

  it("lists every client on the overview with today's count", async () => {
  api.getClients.mockResolvedValue({ content: [client], totalElements: 1, totalPages: 1, number: 0 })
    api.getDiary.mockResolvedValue([booking])
    render(<MemoryRouter initialEntries={["/booking-agency"]}><BookingAgencyPage /></MemoryRouter>)
    expect(await screen.findByText("Glow Salon")).toBeTruthy()
    await waitFor(() => expect(screen.getAllByText("1").length).toBeGreaterThan(0))
  })

  const invoice = { id: "i1", invoiceNumber: "INV-1", clientId: "c1", periodStart: "2026-11-01", periodEnd: "2026-11-30", invoiceDate: "2026-12-01", dueDate: "2026-12-08",
    subtotal: 2500, vatAmount: 375, total: 2875, amountPaid: 0, balance: 2875, status: "OVERDUE", sentAt: "2026-12-01T08:00:00Z", paidAt: null }

  function openInvoices(opts: { creditOnAccount?: number; invoices?: unknown[] } = {}) {
    setup(opts)
    api.getInvoices.mockResolvedValue({ content: opts.invoices ?? [invoice], totalElements: 1, totalPages: 1, number: 0 })
    vi.mocked(fetchBankAccounts).mockResolvedValue([{ id: "ba1", bankName: "FNB", accountName: "Business cheque" }])
    return render(<MemoryRouter initialEntries={["/booking-agency?client=c1&tab=invoices"]}><BookingAgencyPage /></MemoryRouter>)
  }

  it("records a payment into the chosen bank account", async () => {
    api.recordPayment.mockResolvedValue({ ...invoice, status: "PAID", balance: 0 })
    openInvoices()
    fireEvent.click(await screen.findByText("Record payment"))
    await screen.findByText(/FNB/)
    fireEvent.click(screen.getAllByText("Record payment").pop() as HTMLElement)
    await waitFor(() => expect(api.recordPayment).toHaveBeenCalled())
    expect(api.recordPayment.mock.calls[0][1].bankAccountId).toBe("ba1")
    expect(api.recordPayment.mock.calls[0][1].amount).toBe(2875)
  })

  it("voids an unpaid invoice with a reason", async () => {
    api.voidInvoice.mockResolvedValue({ ...invoice, status: "VOID" })
    openInvoices()
    const voidButtons = await screen.findAllByText("Void")
    fireEvent.click(voidButtons[0])
    fireEvent.change(await screen.findByPlaceholderText("e.g. Wrong amount"), { target: { value: "Wrong amount" } })
    fireEvent.click(screen.getByRole("button", { name: "Void invoice" }))
    await waitFor(() => expect(api.voidInvoice).toHaveBeenCalledWith("i1", "Wrong amount"))
  })

  it("shows what the client owes by age on the statement", async () => {
    api.getStatement.mockResolvedValue({ clientId: "c1", clientName: "Glow Salon", asOf: "2026-12-14", totalOutstanding: 2875, buckets: { D1_30: 2875 },
      lines: [{ invoiceId: "i1", invoiceNumber: "INV-1", invoiceDate: "2026-12-01", dueDate: "2026-12-08", total: 2875, amountPaid: 0, balance: 2875, daysOverdue: 6, bucket: "D1_30" }] })
    openInvoices()
    fireEvent.click(await screen.findByText("Statement"))
    expect(await screen.findByText("6 days overdue")).toBeTruthy()
  })

  const owing = { clientId: "c1", clientName: "Glow Salon", asOf: "2026-12-14", totalOutstanding: 2875, buckets: { D1_30: 2875 },
    lines: [{ invoiceId: "i1", invoiceNumber: "INV-1", invoiceDate: "2026-12-01", dueDate: "2026-12-08", total: 2875, amountPaid: 0, balance: 2875, daysOverdue: 6, bucket: "D1_30" }] }

  it("asks before it emails the statement, then says where it went", async () => {
    api.getStatement.mockResolvedValue(owing)
    api.emailStatement.mockResolvedValue("lerato@glow.co.za")
    openInvoices()
    fireEvent.click(await screen.findByText("Statement"))
    await screen.findByText("6 days overdue")
    fireEvent.click(screen.getByRole("button", { name: "Email to client" }))
    expect(await screen.findByText(/This emails the statement as a PDF to lerato@glow.co.za/)).toBeTruthy()
    expect(api.emailStatement).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Yes, send it" }))
    await waitFor(() => expect(api.emailStatement).toHaveBeenCalledWith("c1"))
    expect(await screen.findByText(/The statement was sent to lerato@glow.co.za/)).toBeTruthy()
  })

  it("does not email a statement when nothing is owed", async () => {
    api.getStatement.mockResolvedValue({ ...owing, lines: [], totalOutstanding: 0 })
    openInvoices()
    fireEvent.click(await screen.findByText("Statement"))
    await screen.findByText("Nothing owed")
    expect((screen.getByRole("button", { name: "Email to client" }) as HTMLButtonElement).disabled).toBe(true)
  })

  const preview = { billableBookings: 123, includedBookings: 100, extraBookings: 23, subtotal: 2787.5, problem: null,
    lines: [{ description: "Booking management retainer, December 2026", unit: "month", quantity: 1, unitPrice: 2500, amount: 2500 },
            { description: "Extra bookings, December 2026", unit: "booking", quantity: 23, unitPrice: 12.5, amount: 287.5 }] }

  it("shows what the invoice will contain before it is made", async () => {
    api.previewInvoice.mockResolvedValue(preview)
    api.generateInvoice.mockResolvedValue(invoice)
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: /Generate this month/ }))
    expect(await screen.findByText("Extra bookings, December 2026")).toBeTruthy()
    expect(screen.getByText(/123 this month, 23 above the 100 included/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Create draft invoice" }))
    await waitFor(() => expect(api.generateInvoice).toHaveBeenCalled())
    expect(api.generateInvoice.mock.calls[0][1].extraLines).toEqual([])
  })

  it("shows the contacts and minutes handled on the invoice preview", async () => {
    api.previewInvoice.mockResolvedValue({ ...preview, billableContacts: 130, extraContacts: 30, handledMinutes: 95,
      lines: [...preview.lines, { description: "Extra contacts handled, December 2026 (130 handled, 100 included)", unit: "contact", quantity: 30, unitPrice: 8.5, amount: 255 }] })
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: /Generate this month/ }))
    expect(await screen.findByText(/Extra contacts handled, December 2026/)).toBeTruthy()
    expect(screen.getByText(/130, 30 above the included, 95 minutes \(spam not counted\)/)).toBeTruthy()
  })

  it("adds a one-off line to the invoice", async () => {
    api.previewInvoice.mockResolvedValue(preview)
    api.generateInvoice.mockResolvedValue(invoice)
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: /Generate this month/ }))
    await screen.findByText("Extra bookings, December 2026")
    fireEvent.click(screen.getByRole("button", { name: /Add a line/ }))
    fireEvent.change(screen.getByLabelText("Extra line 1 description"), { target: { value: "Setup fee" } })
    fireEvent.change(screen.getByLabelText("Extra line 1 price"), { target: { value: "500" } })
    expect(await screen.findByText(/Subtotal/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Create draft invoice" }))
    await waitFor(() => expect(api.generateInvoice).toHaveBeenCalled())
    expect(api.generateInvoice.mock.calls[0][1].extraLines).toEqual([{ description: "Setup fee", quantity: 1, unitPrice: 500 }])
  })

  it("will not make an invoice with nothing on it, or for a period already invoiced", async () => {
    api.previewInvoice.mockResolvedValue({ ...preview, lines: [], subtotal: 0, extraBookings: 0, problem: "There is nothing to invoice." })
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: /Generate this month/ }))
    expect(await screen.findByText(/nothing to invoice yet/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Create draft invoice" }) as HTMLButtonElement).disabled).toBe(true)
    cleanup()
    api.previewInvoice.mockResolvedValue({ ...preview, problem: "This client has already been invoiced for this period." })
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: /Generate this month/ }))
    expect(await screen.findByText(/already been invoiced/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Create draft invoice" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("credits part of an invoice with a reason", async () => {
    api.getCreditNotes.mockResolvedValue([])
    api.createCreditNote.mockResolvedValue({ id: "cn1", creditNumber: "BAC00001" })
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: "Credit" }))
    const create = await screen.findByRole("button", { name: "Create credit note" })
    expect((create as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByRole("textbox", { name: /Amount to credit/ }), { target: { value: "500" } })
    fireEvent.change(screen.getByRole("textbox", { name: "Reason" }), { target: { value: "Service was down" } })
    expect((screen.getByRole("button", { name: "Create credit note" }) as HTMLButtonElement).disabled).toBe(false)
    fireEvent.click(screen.getByRole("button", { name: "Create credit note" }))
    await waitFor(() => expect(api.createCreditNote).toHaveBeenCalledWith("i1", { amount: 500, reason: "Service was down" }))
  })

  it("credits a paid invoice and says the money stays on the account", async () => {
    api.getCreditNotes.mockResolvedValue([])
    api.createCreditNote.mockResolvedValue({ id: "cn2", creditNumber: "BAC00002" })
    openInvoices({ invoices: [{ ...invoice, status: "PAID", amountPaid: 2875, balance: 0, creditable: 2875 }] })
    fireEvent.click(await screen.findByRole("button", { name: "Credit" }))
    await screen.findByRole("button", { name: "Create credit note" })
    fireEvent.change(screen.getByRole("textbox", { name: /Amount to credit/ }), { target: { value: "500" } })
    fireEvent.change(screen.getByRole("textbox", { name: "Reason" }), { target: { value: "Service was down" } })
    expect(screen.getByText(/R 500.00 of this was already paid/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Create credit note" }))
    await waitFor(() => expect(api.createCreditNote).toHaveBeenCalledWith("i1", { amount: 500, reason: "Service was down" }))
  })

  it("uses credit on account against an invoice that is still owed", async () => {
    api.applyCredit.mockResolvedValue({ ...invoice, balance: 2475 })
    openInvoices({ creditOnAccount: 400 })
    expect(await screen.findByText(/credit on account\. Use it on an invoice/)).toBeTruthy()
    fireEvent.click(await screen.findByRole("button", { name: "Use credit" }))
    const inputs = await screen.findAllByRole("textbox", { name: /Amount to use/ })
    expect((inputs[0] as HTMLInputElement).value).toBe("400")
    const buttons = screen.getAllByRole("button", { name: "Use credit" })
    fireEvent.click(buttons[buttons.length - 1])
    await waitFor(() => expect(api.applyCredit).toHaveBeenCalledWith("i1", { amount: 400 }))
  })

  it("offers no credit button when the client has none", async () => {
    openInvoices({ creditOnAccount: 0 })
    await screen.findByRole("button", { name: "Record payment" })
    expect(screen.queryByRole("button", { name: "Use credit" })).toBeNull()
  })

  const message = { id: "m1", clientId: "c1", callerName: "Thandi", callerPhone: "082 555 1234", callerEmail: null, body: "Please call me back.", urgency: "NORMAL", status: "NEW",
    takenByName: "Sam", takenAt: "2026-12-14T07:00:00Z", emailedAt: "2026-12-14T07:00:05Z", readAt: null, readBy: null, nudgeCount: 0, closedAt: null, closedByName: null }

  function openMessages(opts: { messages?: unknown[] } = {}) {
    setup(opts)
    return render(<MemoryRouter initialEntries={["/booking-agency?client=c1&tab=messages"]}><BookingAgencyPage /></MemoryRouter>)
  }

  it("takes a message for the client and sends it", async () => {
    api.takeMessage.mockResolvedValue({ ...message })
    openMessages()
    const save = await screen.findByRole("button", { name: "Save and email the client" })
    expect((save as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByRole("textbox", { name: "Caller's name" }), { target: { value: "Thandi" } })
    fireEvent.change(screen.getByRole("textbox", { name: "Phone" }), { target: { value: "082 555 1234" } })
    fireEvent.change(screen.getByRole("textbox", { name: /^Message/ }), { target: { value: "Please call me back." } })
    fireEvent.click(screen.getByRole("checkbox"))
    expect((screen.getByRole("button", { name: "Save and email the client" }) as HTMLButtonElement).disabled).toBe(false)
    fireEvent.click(screen.getByRole("button", { name: "Save and email the client" }))
    await waitFor(() => expect(api.takeMessage).toHaveBeenCalledWith("c1", { callerName: "Thandi", callerPhone: "082 555 1234", callerEmail: null, body: "Please call me back.", urgency: "URGENT" }))
  })

  it("lists messages with whether the client has read them, and closes one", async () => {
    api.closeMessage.mockResolvedValue({ ...message, status: "CLOSED" })
    openMessages({ messages: [message] })
    expect(await screen.findByText("Please call me back.")).toBeTruthy()
    expect(screen.getByText("Not read")).toBeTruthy()
    expect(screen.getByText(/, not read yet/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Close" }))
    await waitFor(() => expect(api.closeMessage).toHaveBeenCalledWith("c1", "m1"))
  })

  const rulebook = { id: "r1", clientId: "c1", version: 1, status: "DRAFT", greeting: "Good day, Glow Salon.", closing: "", bookingRules: "", faqs: [], contacts: [],
    createdByName: "Sam", createdAt: "2026-12-14T07:00:00Z", updatedByName: "Sam", updatedAt: "2026-12-14T07:00:00Z", sentAt: null, sentByName: null,
    decidedAt: null, decidedBy: null, decidedVia: null, decisionNote: null }

  function openRulebook(r: unknown) {
    setup({ rulebook: r })
    return render(<MemoryRouter initialEntries={["/booking-agency?client=c1&tab=rulebook"]}><BookingAgencyPage /></MemoryRouter>)
  }

  it("writes a rulebook and sends it to the client for approval", async () => {
    api.saveRulebook.mockResolvedValue({ ...rulebook })
    api.sendRulebook.mockResolvedValue({ ...rulebook, status: "SENT", emailed: true })
    openRulebook({ approved: null, open: null, history: [] })
    expect(await screen.findByText(/No approved rulebook yet/)).toBeTruthy()
    const send = () => screen.getByRole("button", { name: /send to the client/i }) as HTMLButtonElement
    expect(send().disabled).toBe(true)
    fireEvent.change(screen.getByRole("textbox", { name: /^Greeting/ }), { target: { value: "Good day, Glow Salon." } })
    fireEvent.click(screen.getByRole("button", { name: /Add a question/ }))
    fireEvent.change(screen.getByLabelText("Question 1"), { target: { value: "Walk-ins?" } })
    expect(screen.getByText("Question 1 needs both a question and an answer.")).toBeTruthy()
    expect(send().disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Answer 1"), { target: { value: "Yes, if there is space." } })
    expect(send().disabled).toBe(false)
    fireEvent.click(send())
    await waitFor(() => expect(api.sendRulebook).toHaveBeenCalledWith("c1"))
    expect(api.saveRulebook).toHaveBeenCalledWith("c1", { greeting: "Good day, Glow Salon.", closing: "", bookingRules: "", faqs: [{ question: "Walk-ins?", answer: "Yes, if there is space." }], contacts: [] })
  })

  it("cannot change a version while the client is deciding, but can take it back", async () => {
    api.withdrawRulebook.mockResolvedValue({ ...rulebook })
    openRulebook({ approved: null, open: { ...rulebook, status: "SENT", sentAt: "2026-12-14T08:00:00Z", sentByName: "Sam" }, history: [] })
    expect(await screen.findByText("Waiting for the client")).toBeTruthy()
    expect(screen.queryByRole("textbox", { name: /^Greeting/ })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Take it back to change it" }))
    await waitFor(() => expect(api.withdrawRulebook).toHaveBeenCalledWith("c1"))
  })

  it("shows what the client asked to change", async () => {
    openRulebook({ approved: null, open: { ...rulebook, status: "CHANGES_ASKED", decidedAt: "2026-12-14T09:00:00Z", decidedBy: "lerato@glow.co.za", decidedVia: "PORTAL", decisionNote: "Add our Saturday hours." }, history: [] })
    expect(await screen.findByText("Client asked for changes")).toBeTruthy()
    expect(screen.getByText("Add our Saturday hours.")).toBeTruthy()
    expect(screen.getByRole("textbox", { name: /^Greeting/ })).toBeTruthy()
  })

  it("records that the client agreed outside the portal, with a note", async () => {
    api.agreeRulebook.mockResolvedValue({ ...rulebook, status: "APPROVED" })
    openRulebook({ approved: null, open: { ...rulebook, status: "SENT", sentAt: "2026-12-14T08:00:00Z" }, history: [] })
    fireEvent.click(await screen.findByRole("button", { name: "The client agreed outside the portal" }))
    const rec = screen.getByRole("button", { name: "Record as agreed" }) as HTMLButtonElement
    expect(rec.disabled).toBe(true)
    fireEvent.change(screen.getByRole("textbox", { name: /How did they agree/ }), { target: { value: "By phone with Lerato" } })
    expect(rec.disabled).toBe(false)
    fireEvent.click(rec)
    await waitFor(() => expect(api.agreeRulebook).toHaveBeenCalledWith("c1", "By phone with Lerato"))
  })

  it("shows the approved version read-only with who approved it", async () => {
    openRulebook({ approved: { ...rulebook, status: "APPROVED", decidedAt: "2026-12-14T09:00:00Z", decidedBy: "lerato@glow.co.za", decidedVia: "PORTAL" }, open: null, history: [] })
    expect(await screen.findByText("Version 1 is what agents follow")).toBeTruthy()
    expect(screen.getByText(/Approved by lerato@glow.co.za in the portal/)).toBeTruthy()
  })

  const interaction = { id: "x1", clientId: "c1", channel: "CALL", direction: "IN", outcome: "BOOKED", callerName: "Thandi", callerPhone: "082 555 1234", startedAt: "2026-12-14T07:00:00Z",
    durationSeconds: 240, notes: "Booked a haircut", agentName: "Sam", loggedAt: "2026-12-14T07:05:00Z" }

  function openLog(opts: { interactions?: unknown[]; summary?: unknown } = {}) {
    setup(opts)
    return render(<MemoryRouter initialEntries={["/booking-agency?client=c1&tab=interactions"]}><BookingAgencyPage /></MemoryRouter>)
  }

  it("shows the month's summary and the logged contacts", async () => {
    openLog({ interactions: [interaction], summary: { month: "2026-12", total: 1, totalMinutes: 4, byOutcome: { BOOKED: 1 }, byChannel: { CALL: 1 } } })
    expect(await screen.findByText("Booked a haircut")).toBeTruthy()
    expect(screen.getByText(/1 contact handled, 4 minutes in all: 1 booked/)).toBeTruthy()
    expect(screen.getByText("4 min")).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Change" })).toBeNull()
  })

  it("logs a contact", async () => {
    api.logInteraction.mockResolvedValue(interaction)
    openLog()
    fireEvent.click(await screen.findByRole("button", { name: "Log a contact" }))
    const logIt = await screen.findByRole("button", { name: "Log it" })
    expect((logIt as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByRole("combobox", { name: "What came of it" }), { target: { value: "BOOKED" } })
    fireEvent.change(screen.getByRole("textbox", { name: "Minutes (optional)" }), { target: { value: "4" } })
    await waitFor(() => expect((screen.getByRole("button", { name: "Log it" }) as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByRole("button", { name: "Log it" }))
    await waitFor(() => expect(api.logInteraction).toHaveBeenCalledTimes(1))
    const [clientId, body] = api.logInteraction.mock.calls[0]
    expect(clientId).toBe("c1")
    expect(body).toMatchObject({ channel: "CALL", direction: "IN", outcome: "BOOKED", durationMinutes: 4, callerName: null, notes: null })
  })

  it("shows what an invoice is made of", async () => {
    api.getInvoiceLines.mockResolvedValue([
      { description: "Monthly retainer (100 bookings included)", unit: "month", quantity: 1, unitPrice: 2500, amount: 2500 },
      { description: "Extra bookings", unit: "booking", quantity: 12, unitPrice: 12.5, amount: 150 },
    ])
    openInvoices()
    fireEvent.click(await screen.findByLabelText("See what INV-1 is made of"))
    expect(await screen.findByText("Monthly retainer (100 bookings included)")).toBeTruthy()
    expect(screen.getByText("Extra bookings")).toBeTruthy()
    expect(api.getInvoiceLines).toHaveBeenCalledWith("i1")
  })

  it("emails a credit note only after a second click", async () => {
    api.getCreditNotes.mockResolvedValue([{ id: "cn1", invoiceId: "i1", creditNumber: "BAC00001", issueDate: "2026-12-10", reason: "Goodwill", total: 50 }])
    api.emailCreditNote.mockResolvedValue("lerato@glow.co.za")
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: "Credit" }))
    fireEvent.click(await screen.findByLabelText("Email BAC00001 to the client"))
    expect(api.emailCreditNote).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText("Yes, send it"))
    await waitFor(() => expect(api.emailCreditNote).toHaveBeenCalledWith("cn1"))
    expect(await screen.findByText("The credit note was sent to lerato@glow.co.za.")).toBeTruthy()
  })

  it("will not let the credit be more than what has not been credited yet", async () => {
    api.getCreditNotes.mockResolvedValue([])
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: "Credit" }))
    await screen.findByRole("button", { name: "Create credit note" })
    fireEvent.change(screen.getByRole("textbox", { name: /Amount to credit/ }), { target: { value: "99999" } })
    fireEvent.change(screen.getByRole("textbox", { name: "Reason" }), { target: { value: "Because" } })
    expect(screen.getByText(/more than what has not been credited yet/)).toBeTruthy()
    expect((screen.getByRole("button", { name: "Create credit note" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("lists existing credit notes and downloads one", async () => {
    api.getCreditNotes.mockResolvedValue([{ id: "cn1", invoiceId: "i1", creditNumber: "BAC00001", issueDate: "2026-12-10", reason: "Goodwill", subtotal: 100, vatAmount: 15, total: 115, createdByName: "A", createdAt: "2026-12-10T08:00:00Z" }])
    api.downloadCreditNotePdf.mockResolvedValue(undefined)
    openInvoices()
    fireEvent.click(await screen.findByRole("button", { name: "Credit" }))
    expect(await screen.findByText(/BAC00001/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Download PDF for BAC00001" }))
    await waitFor(() => expect(api.downloadCreditNotePdf).toHaveBeenCalledWith("cn1", "BAC00001"))
  })

  it("downloads the invoice as a PDF", async () => {
    api.downloadInvoicePdf.mockResolvedValue(undefined)
    openInvoices()
    fireEvent.click(await screen.findByLabelText("Download PDF for INV-1"))
    await waitFor(() => expect(api.downloadInvoicePdf).toHaveBeenCalledWith("i1", "INV-1"))
  })

  describe("by permission", () => {
    it("an agent (read and book) can book but sees no invoices, portal, privacy or setup buttons", async () => {
      signInAs("BOOKINGAGENCY_READ", "BOOKINGAGENCY_BOOK")
      const { container } = setup()
      await gridBlock(container)
      expect(screen.getByText("New booking")).toBeTruthy()
      expect(screen.queryByText("Invoices")).toBeNull()
      expect(screen.queryByText("Portal access")).toBeNull()
      expect(screen.queryByText("Privacy")).toBeNull()
      expect(screen.queryByText("Days off")).toBeNull()
      expect(screen.queryByLabelText("More")).toBeNull()
    })

    it("a billing clerk sees invoices but cannot start a booking", async () => {
      signInAs("BOOKINGAGENCY_READ", "BOOKINGAGENCY_BILLING")
      const { container } = setup()
      await gridBlock(container)
      expect(screen.getByText("Invoices")).toBeTruthy()
      expect(screen.queryByText("New booking")).toBeNull()
      fireEvent.click(await gridBlock(container))
      await screen.findByText("BK-1")
      expect(screen.queryByText("Complete")).toBeNull()
    })

    it("a link to a tab the person may not use lands on the diary", async () => {
      signInAs("BOOKINGAGENCY_READ", "BOOKINGAGENCY_BOOK")
      setup({ tab: "invoices" })
      await waitFor(() => expect(screen.getAllByRole("tab", { selected: true })[0].textContent).toBe("Diary"))
    })

    it("a manager (the old permission) still sees everything but privacy", async () => {
      signInAs("BOOKINGAGENCY_READ", "BOOKINGAGENCY_MANAGE")
      const { container } = setup()
      await gridBlock(container)
      for (const t of ["Invoices", "Portal access", "New booking"]) expect(screen.getByText(t)).toBeTruthy()
      expect(screen.queryByText("Privacy")).toBeNull()
    })
  })

  it("shows the privacy tab to an administrator, with the access log, and removal needs the client deactivated", async () => {
    api.getPrivacy.mockResolvedValue({ operatorAgreementOn: null, operatorAgreementRef: null, lastExportAt: null, customerDataRemovedAt: null, bookings: 12, customers: 9 })
    api.getAccessLog.mockResolvedValue([{ id: "l1", bookingId: null, userId: "u1", userName: "Sam Agent", action: "DIARY_VIEW", detail: "Diary", at: "2026-12-13T08:00:00Z" }])
    setup({ tab: "privacy" })
    expect(await screen.findByText(/no signed operator agreement/)).toBeTruthy()
    expect(await screen.findByText("Opened the diary")).toBeTruthy()
    expect((screen.getByRole("button", { name: "Remove customer details" }) as HTMLButtonElement).disabled).toBe(true)
  })
})
