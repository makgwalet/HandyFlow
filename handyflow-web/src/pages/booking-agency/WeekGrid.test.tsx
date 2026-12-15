import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { WeekGrid } from "./WeekGrid"
import type { BookAgencyBooking, BookAgencyResource, Closure } from "../../types/bookingAgency.types"

const WEEK = ["2026-12-14", "2026-12-15", "2026-12-16", "2026-12-17", "2026-12-18", "2026-12-19", "2026-12-20"]
const res = (id: string, name: string): BookAgencyResource => ({ id, clientId: "c", name, roleDescription: null, workingHoursStart: "08:00:00", workingHoursEnd: "17:00:00", active: true } as unknown as BookAgencyResource)
const bk = (id: string, date: string, start: string, end: string, resourceId: string, name: string): BookAgencyBooking => ({
  id, bookingNumber: id, resourceId, resourceName: name, offeringName: "Cut", customerName: `Cust ${id}`, customerPhone: null,
  startDatetime: `${date}T${start}:00`, endDatetime: `${date}T${end}:00`, status: "CONFIRMED",
} as unknown as BookAgencyBooking)

function setup(over: Partial<React.ComponentProps<typeof WeekGrid>> = {}) {
  const props = {
    week: WEEK, today: "2026-12-14", resources: [res("r1", "Thandi"), res("r2", "Sipho")], hours: {}, closures: [] as Closure[], personId: null as string | null,
    bookings: [bk("a", "2026-12-16", "10:00", "11:00", "r1", "Thandi"), bk("b", "2026-12-16", "10:30", "11:30", "r2", "Sipho"), bk("c", "2026-12-17", "09:00", "10:00", "r2", "Sipho")],
    onOpen: vi.fn(), onSlot: vi.fn(), onNotice: vi.fn(), onDay: vi.fn(), ...over,
  }
  render(<WeekGrid {...props} />)
  return props
}

afterEach(cleanup)

describe("WeekGrid", () => {
  it("shows seven day headings and every booking", () => {
    setup()
    for (const d of WEEK) expect(screen.getByLabelText(`Open ${d}`)).toBeTruthy()
    expect(screen.getAllByRole("button", { name: /Cust/ })).toHaveLength(3)
  })

  it("shows only the chosen person's bookings", () => {
    setup({ personId: "r2" })
    expect(screen.getAllByRole("button", { name: /Cust/ })).toHaveLength(2)
    expect(screen.queryByRole("button", { name: /Cust a/ })).toBeNull()
  })

  it("opens a booking, and a day from its heading", () => {
    const p = setup()
    fireEvent.click(screen.getByRole("button", { name: /Cust c/ }))
    expect(p.onOpen).toHaveBeenCalledWith(expect.objectContaining({ id: "c" }))
    fireEvent.click(screen.getByLabelText("Open 2026-12-18"))
    expect(p.onDay).toHaveBeenCalledWith("2026-12-18")
  })

  it("puts overlapping bookings side by side", () => {
    setup()
    const a = screen.getByRole("button", { name: /Cust a/ }) as HTMLElement
    const b = screen.getByRole("button", { name: /Cust b/ }) as HTMLElement
    expect(a.style.width).toContain("50%")
    expect(b.style.left).toContain("50%")
  })

  it("tells the person why a click on a closed day does nothing", () => {
    const closure = { id: "x", clientId: "c", resourceId: null, dateFrom: "2026-12-16", dateTo: "2026-12-16", reason: "Public holiday" } as unknown as Closure
    const p = setup({ closures: [closure], bookings: [] })
    const col = document.querySelector('[data-date="2026-12-16"]') as HTMLElement
    fireEvent.click(col, { clientY: 100 })
    expect(p.onNotice).toHaveBeenCalledWith("Everyone is closed: Public holiday.")
    expect(p.onSlot).not.toHaveBeenCalled()
  })

  it("starts a booking on a free future day with someone who is working", () => {
    const p = setup({ bookings: [] })
    const col = document.querySelector('[data-date="2026-12-17"]') as HTMLElement
    col.getBoundingClientRect = () => ({ top: 0, left: 0, right: 100, bottom: 600, width: 100, height: 600, x: 0, y: 0, toJSON: () => ({}) })
    fireEvent.click(col, { clientY: 64 * 3 }) // three hours below the first row
    expect(p.onSlot).toHaveBeenCalledTimes(1)
    const [resourceId, date, time] = (p.onSlot as ReturnType<typeof vi.fn>).mock.calls[0]
    expect(["r1", "r2"]).toContain(resourceId)
    expect(date).toBe("2026-12-17")
    expect(time).toMatch(/^\d\d:00$/)
  })
})
