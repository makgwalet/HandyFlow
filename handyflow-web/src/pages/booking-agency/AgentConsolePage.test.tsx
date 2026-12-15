import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { AgentConsolePage } from "./AgentConsolePage"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { useAuthStore } from "../../store/auth.store"

vi.mock("../../api/bookingAgency.api", () => {
  const fn = () => vi.fn()
  return { bookingAgencyApi: { lookupClients: fn(), getClients: fn(), getRulebook: fn(), getMessages: fn(), takeMessage: fn(), getInteractions: fn(), getInteractionSummary: fn(), logInteraction: fn(), getResources: fn(), getOfferings: fn(), getWeeklyHours: fn(), getBookings: fn(), getAvailability: fn(), getDiary: fn(), createBooking: fn() } }
})

const api = bookingAgencyApi as unknown as Record<string, ReturnType<typeof vi.fn>>
const client = { id: "c1", tradingName: "Glow Salon", businessType: "Hair salon", timezone: "Africa/Johannesburg", contactName: "Lerato", contactEmail: "lerato@glow.co.za", contactPhone: "082 555 1234",
  answeringNumber: "011 555 0100", onboardedAt: "2026-01-01", status: "ACTIVE", notes: "Never book colour on Mondays.", createdAt: "2026-01-01T00:00:00Z", monthlyRetainerAmount: 2500 }
const hit = { id: "c1", tradingName: "Glow Salon", businessType: "Hair salon", contactName: "Lerato", contactPhone: "082 555 1234", answeringNumber: "011 555 0100", status: "ACTIVE", matchedOn: "Number we answer for" }
const approved = { id: "r1", clientId: "c1", version: 2, status: "APPROVED", greeting: "Good day, Glow Salon, how can I help?", closing: "Thank you for calling.", bookingRules: "Colour needs 2 hours.",
  faqs: [{ question: "Walk-ins?", answer: "Yes if there is space." }], contacts: [{ name: "Lerato", role: "Owner", phone: "0825551234", email: "", when: "Urgent only" }],
  decidedAt: "2026-12-14T09:00:00Z", decidedBy: "lerato@glow.co.za", decidedVia: "PORTAL", decisionNote: null }

function show(start = "/booking-agency/console") {
  return render(<MemoryRouter initialEntries={[start]}><AgentConsolePage /></MemoryRouter>)
}

describe("agent console", () => {
  beforeEach(() => {
    vi.clearAllMocks()
    useAuthStore.setState({ user: { permissions: ["BOOKINGAGENCY_READ", "BOOKINGAGENCY_BOOK"] } as never, isAuthenticated: true })
    api.lookupClients.mockResolvedValue([hit])
    api.getClients.mockResolvedValue({ content: [client], totalElements: 1, totalPages: 1, number: 0 })
    api.getRulebook.mockResolvedValue({ approved, open: null, history: [] })
    api.getMessages.mockResolvedValue([])
    api.getInteractions.mockResolvedValue([])
    api.getInteractionSummary.mockResolvedValue({ month: "2026-12", total: 0, totalMinutes: 0, byOutcome: {}, byChannel: {} })
  })
  afterEach(() => cleanup())

  it("waits for two characters, finds the client by the number that rang, and opens the script", async () => {
    show()
    const box = screen.getByRole("textbox", { name: "Number or name" })
    fireEvent.change(box, { target: { value: "0" } })
    await new Promise(r => setTimeout(r, 400))
    expect(api.lookupClients).not.toHaveBeenCalled()
    fireEvent.change(box, { target: { value: "011 555 0100" } })
    fireEvent.click(await screen.findByText("Glow Salon"))
    expect(api.lookupClients).toHaveBeenCalledWith("011 555 0100")
    expect(await screen.findByText("Good day, Glow Salon, how can I help?")).toBeTruthy()
    expect(screen.getByText("Never book colour on Mondays.")).toBeTruthy()
    expect(screen.getByText("Colour needs 2 hours.")).toBeTruthy()
    expect(screen.getByRole("link", { name: /Open the diary/ }).getAttribute("href")).toBe("/booking-agency?client=c1&tab=diary")
  })

  it("says so when nothing matches", async () => {
    api.lookupClients.mockResolvedValue([])
    show()
    fireEvent.change(screen.getByRole("textbox", { name: "Number or name" }), { target: { value: "Nobody" } })
    expect(await screen.findByText(/No client matches/)).toBeTruthy()
  })

  it("warns when the client has no approved rulebook", async () => {
    api.getRulebook.mockResolvedValue({ approved: null, open: { ...approved, status: "SENT" }, history: [] })
    show("/booking-agency/console?client=c1")
    expect(await screen.findByText(/has not approved a rulebook yet/)).toBeTruthy()
  })

  it("warns about an inactive client", async () => {
    api.getClients.mockResolvedValue({ content: [{ ...client, status: "INACTIVE" }], totalElements: 1, totalPages: 1, number: 0 })
    show("/booking-agency/console?client=c1")
    expect(await screen.findByText(/This client is inactive/)).toBeTruthy()
  })

  it("takes a message and logs the contact from the same screen", async () => {
    api.takeMessage.mockResolvedValue({ id: "m1", callerName: "Thandi", emailedAt: "2026-12-14T07:00:05Z" })
    show("/booking-agency/console?client=c1")
    fireEvent.click(await screen.findByRole("button", { name: "Take a message" }))
    expect(await screen.findByRole("button", { name: "Save and email the client" })).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Log the contact" }))
    await waitFor(() => expect(api.getInteractions).toHaveBeenCalled())
  })

  it("filters the questions while the caller waits", async () => {
    const many = { ...approved, faqs: ["Walk-ins?", "Hours?", "Parking?", "Prices?"].map(q => ({ question: q, answer: `About ${q}` })) }
    api.getRulebook.mockResolvedValue({ approved: many, open: null, history: [] })
    show("/booking-agency/console?client=c1")
    fireEvent.change(await screen.findByLabelText("Find a question"), { target: { value: "park" } })
    expect(screen.getByText("Parking?")).toBeTruthy()
    expect(screen.queryByText("Hours?")).toBeNull()
  })

  describe("booking from the console", () => {
    const service = { id: "o1", clientId: "c1", name: "Cut and blow dry", durationMinutes: 60, bufferMinutes: 0, price: 250, active: true }
    const person = { id: "p1", clientId: "c1", name: "Nomsa", roleDescription: null, workingHoursStart: "08:00:00", workingHoursEnd: "17:00:00", active: true }
    beforeEach(() => {
      api.getResources.mockResolvedValue([person])
      api.getOfferings.mockResolvedValue([service])
      api.getWeeklyHours.mockResolvedValue({ resourceId: "p1", custom: false, days: [] })
      api.getBookings.mockResolvedValue({ content: [], totalElements: 0, totalPages: 1, number: 0 })
      api.getDiary.mockResolvedValue([])
      api.getAvailability.mockResolvedValue({ clientId: "c1", offeringId: "o1", date: "2026-12-15", durationMinutes: 60, bufferMinutes: 0, resources: [{ resourceId: "p1", resourceName: "Nomsa", starts: ["10:00:00", "11:00:00"] }] })
    })

    it("books, then opens the contact log with the outcome and the booking already filled in", async () => {
      const made = { id: "b1", bookingNumber: "BK00042", clientId: "c1", resourceId: "p1", resourceName: "Nomsa", offeringId: "o1", offeringName: "Cut and blow dry", customerName: "Thandi Mokoena",
        customerPhone: "082 555 9999", customerEmail: null, startDatetime: "2026-12-15T10:00:00", endDatetime: "2026-12-15T11:00:00", status: "CONFIRMED" }
      api.createBooking.mockResolvedValue(made)
      show("/booking-agency/console?client=c1")
      fireEvent.click(await screen.findByRole("button", { name: /Book now/ }))
      fireEvent.click(await screen.findByText("10:00"))
      fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Thandi Mokoena" } })
      fireEvent.change(screen.getByLabelText("Phone"), { target: { value: "082 555 9999" } })
      fireEvent.click(screen.getByRole("button", { name: "Confirm booking" }))
      await waitFor(() => expect(api.createBooking).toHaveBeenCalledWith("c1", expect.objectContaining({ resourceId: "p1", offeringId: "o1", customerName: "Thandi Mokoena", customerPhone: "082 555 9999" })))
      expect(await screen.findByDisplayValue(/Booked BK00042: Cut and blow dry, 2026-12-15 10:00 with Nomsa/)).toBeTruthy()
      expect(screen.getByDisplayValue("Thandi Mokoena")).toBeTruthy()
      expect((screen.getByRole("option", { name: "Booked" }) as HTMLOptionElement).selected).toBe(true)
    })

    it("opens the new-booking drawer for the chosen client", async () => {
      show("/booking-agency/console?client=c1")
      fireEvent.click(await screen.findByRole("button", { name: /Book now/ }))
      expect(await screen.findByText("New booking")).toBeTruthy()
      await waitFor(() => expect(api.getOfferings).toHaveBeenCalledWith("c1"))
    })

    it("does not load staff and services until the agent asks to book", async () => {
      show("/booking-agency/console?client=c1")
      await screen.findByRole("button", { name: /Book now/ })
      expect(api.getOfferings).not.toHaveBeenCalled()
    })

    it("offers no Book now to someone who can only read", async () => {
      useAuthStore.setState({ user: { permissions: ["BOOKINGAGENCY_READ"] } as never, isAuthenticated: true })
      show("/booking-agency/console?client=c1")
      await screen.findByText("Good day, Glow Salon, how can I help?")
      expect(screen.queryByRole("button", { name: /Book now/ })).toBeNull()
    })

    it("cannot book for an inactive client", async () => {
      api.getClients.mockResolvedValue({ content: [{ ...client, status: "INACTIVE" }], totalElements: 1, totalPages: 1, number: 0 })
      show("/booking-agency/console?client=c1")
      expect((await screen.findByRole("button", { name: /Book now/ }) as HTMLButtonElement).disabled).toBe(true)
    })

    it("says so, and points to a message, when the client has no services", async () => {
      api.getOfferings.mockResolvedValue([])
      show("/booking-agency/console?client=c1")
      fireEvent.click(await screen.findByRole("button", { name: /Book now/ }))
      expect(await screen.findByText(/no services yet/)).toBeTruthy()
    })
  })
})
