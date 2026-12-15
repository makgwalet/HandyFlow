import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { RemindersPage } from "./RemindersPage"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import type { ReminderLog } from "../../types/bookingAgency.types"

vi.mock("../../api/bookingAgency.api", () => ({ bookingAgencyApi: { getReminderLog: vi.fn() } }))
const get = bookingAgencyApi.getReminderLog as unknown as ReturnType<typeof vi.fn>

const log: ReminderLog = {
  days: 14,
  sent: [
    { kind: "BOOKING", at: "2026-12-14T08:05:00Z", clientId: "c1", clientName: "Glow Salon", reference: "BK-1", who: "Thandi", detail: "Reminder for 2026-12-15 10:00 to t@x.co" },
    { kind: "INVOICE", at: "2026-12-12T07:20:00Z", clientId: "c1", clientName: "Glow Salon", reference: "INV-9", who: null, detail: "Payment reminder 1 of 3 to g@x.co" },
  ],
  upcoming: [
    { clientId: "c1", clientName: "Glow Salon", bookingNumber: "BK-1", customerName: "Thandi", customerEmail: "t@x.co", offering: "Haircut", start: "2026-12-15T10:00:00", state: "SENT", reason: "Reminder already sent.", goesOutFrom: null, willSend: false },
    { clientId: "c1", clientName: "Glow Salon", bookingNumber: "BK-2", customerName: "Sipho", customerEmail: null, offering: "Colour", start: "2026-12-15T12:00:00", state: "NO_EMAIL", reason: "No email address for the customer, so no reminder can go.", goesOutFrom: null, willSend: false },
  ],
}

describe("reminder log screen", () => {
  beforeEach(() => { vi.clearAllMocks(); get.mockResolvedValue(log) })
  afterEach(() => cleanup())

  it("says what will not get a reminder, with the reason", async () => {
    render(<RemindersPage onBack={() => {}} onOpenClient={() => {}} />)
    expect(await screen.findByText(/1 booking in the next two days will not get a reminder: 1 with no customer email/)).toBeTruthy()
    expect(screen.getByText("No email address for the customer, so no reminder can go.")).toBeTruthy()
    expect(screen.getByRole("table", { name: "Reminders sent" }).textContent).toContain("Payment reminder")
  })

  it("filters the sent list by kind", async () => {
    render(<RemindersPage onBack={() => {}} onOpenClient={() => {}} />)
    await screen.findByRole("table", { name: "Reminders sent" })
    fireEvent.click(screen.getAllByText("Payment reminder").find(el => el.tagName === "BUTTON")!)
    const t = screen.getByRole("table", { name: "Reminders sent" }).textContent ?? ""
    expect(t).toContain("INV-9")
    expect(t).not.toContain("Reminder for 2026-12-15")
  })

  it("reloads for another number of days", async () => {
    render(<RemindersPage onBack={() => {}} onOpenClient={() => {}} />)
    await screen.findByRole("table", { name: "Reminders sent" })
    fireEvent.click(screen.getByText("30 days"))
    await waitFor(() => expect(get).toHaveBeenCalledWith(30))
  })

  it("opens the client and goes back", async () => {
    const open = vi.fn(), back = vi.fn()
    render(<RemindersPage onBack={back} onOpenClient={open} />)
    await screen.findByRole("table", { name: "Upcoming bookings" })
    fireEvent.click(screen.getAllByText("Glow Salon")[0])
    expect(open).toHaveBeenCalledWith("c1")
    fireEvent.click(screen.getByText("All clients"))
    expect(back).toHaveBeenCalled()
  })

  it("shows the server's message when it cannot load", async () => {
    get.mockRejectedValue({ response: { data: { message: "Not allowed" } } })
    render(<RemindersPage onBack={() => {}} onOpenClient={() => {}} />)
    expect((await screen.findByRole("alert")).textContent).toContain("Not allowed")
  })
})
