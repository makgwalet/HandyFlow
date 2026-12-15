import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"

const { get, post } = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock("axios", () => ({ default: { create: () => ({ get, post }) } }))
import { PublicBookingManagePage } from "./PublicBookingManagePage"

const booking = {
  business: "Salon X", bookingNumber: "BK-1", status: "CONFIRMED", service: "Haircut", withWhom: "Nomsa", date: "2026-12-20", startTime: "10:00:00", endTime: "11:00:00",
  price: 150, canCancel: true, canChange: true, cancelNote: "You can cancel online up to 1 day before your appointment.", phone: null, email: null,
}

function show() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(<QueryClientProvider client={qc}><MemoryRouter initialEntries={["/booking/abc"]}><Routes><Route path="/booking/:token" element={<PublicBookingManagePage />} /></Routes></MemoryRouter></QueryClientProvider>)
}

describe("customer manages their booking", () => {
  beforeEach(() => {
    vi.clearAllMocks()
    get.mockImplementation(async (url: string) => {
      if (url.endsWith("/slots")) return { data: { data: [{ startTime: "09:00:00", endTime: "10:00:00", label: "09:00" }, { startTime: "13:30:00", endTime: "14:30:00", label: "13:30" }] } }
      return { data: { data: booking } }
    })
    post.mockResolvedValue({ data: { data: { ...booking, date: "2026-12-21", startTime: "13:30:00", endTime: "14:30:00" } } })
  })
  afterEach(() => cleanup())

  it("moves the booking to a free time the customer picks", async () => {
    show()
    fireEvent.click(await screen.findByText("Move to another time"))
    fireEvent.click(await screen.findByText("13:30"))
    fireEvent.click(screen.getByText("Move my booking"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/public/booking-manage/abc/move", { date: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/), startTime: "13:30:00" }))
    expect(await screen.findByText(/Monday 21 December 2026, 13:30/)).toBeTruthy()
  })

  it("cannot press Move until a time is picked", async () => {
    show()
    fireEvent.click(await screen.findByText("Move to another time"))
    await screen.findByText("09:00")
    expect((screen.getByText("Move my booking") as HTMLButtonElement).disabled).toBe(true)
    expect(post).not.toHaveBeenCalled()
  })

  it("offers no move once the cut-off has passed", async () => {
    get.mockImplementation(async () => ({ data: { data: { ...booking, canCancel: false, canChange: false, phone: "011 555 0100" } } }))
    show()
    await screen.findByText("Haircut")
    expect(screen.queryByText("Move to another time")).toBeNull()
    expect(screen.getByText(/011 555 0100/)).toBeTruthy()
  })

  it("shows the server's reason when the time was just taken", async () => {
    post.mockRejectedValue({ response: { data: { message: "This time slot is no longer available. Please choose another slot." } } })
    show()
    fireEvent.click(await screen.findByText("Move to another time"))
    fireEvent.click(await screen.findByText("09:00"))
    fireEvent.click(screen.getByText("Move my booking"))
    expect((await screen.findByRole("alert")).textContent).toContain("no longer available")
  })

  it("falls back to Booking Agency when the key is not a Bookings one, and keeps using it", async () => {
    get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/public/booking-manage/abc") throw { response: { status: 404 } }
      if (url.endsWith("/slots")) return { data: { data: [{ startTime: "13:30:00", endTime: "14:30:00", label: "13:30" }] } }
      return { data: { data: booking } }
    })
    show()
    fireEvent.click(await screen.findByText("Move to another time"))
    fireEvent.click(await screen.findByText("13:30"))
    fireEvent.click(screen.getByText("Move my booking"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/public/booking-manage/agency/abc/move", { date: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/), startTime: "13:30:00" }))
    expect(get).toHaveBeenCalledWith("/api/v1/public/booking-manage/agency/abc/slots", expect.anything())
  })

  it("cancels through the Booking Agency path too", async () => {
    get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/public/booking-manage/abc") throw { response: { status: 404 } }
      return { data: { data: booking } }
    })
    post.mockResolvedValue({ data: { data: { ...booking, status: "CANCELLED" } } })
    show()
    fireEvent.click(await screen.findByText("Cancel this booking"))
    fireEvent.click(screen.getByText("Yes, cancel it"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/public/booking-manage/agency/abc/cancel", { reason: null }))
  })

  it("says not found when neither module knows the key", async () => {
    get.mockImplementation(async () => { throw { response: { status: 404 } } })
    show()
    expect(await screen.findByText("We could not find this booking")).toBeTruthy()
  })

  it("does not try Booking Agency after a server error", async () => {
    get.mockImplementation(async () => { throw { response: { status: 500 } } })
    show()
    expect(await screen.findByText("We could not find this booking")).toBeTruthy()
    expect(get).toHaveBeenCalledTimes(1)
  })
})
