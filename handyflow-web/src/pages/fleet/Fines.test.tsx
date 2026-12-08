import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import FinesTab from "./FinesTab"
import { actionsFor, deadlineText, emptyFine, fineBody, fineProblem, nextStages, urgencyTone } from "./fines.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn()
type Args = unknown[]
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: Args) => get(...a), post: (...a: Args) => post(...a), put: (...a: Args) => put(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const page = (c: unknown[]) => ({ content: c, totalElements: c.length, totalPages: 1 })
const fine = (o: object = {}) => ({ id: "f1", vehicleId: "v1", registration: "CA123456", driverId: "d1", driverName: "Thabo Mokoena", driverSource: "TRIP", noticeNumber: "N-100", authority: "RTIA", aarto: true,
  offence: "Speeding 78 in a 60", offenceAt: "2026-10-01T08:30:00Z", location: "N1", penaltyAmount: 1000, discountedAmount: 500, additionalFees: 0, servedOn: "2026-10-05", stage: "INFRINGEMENT_NOTICE",
  status: "OPEN", dueBy: "2026-11-06", daysLeft: 5, urgency: "SOON", amountDueToday: 500, nominatedName: null, nominationReference: null, paidOn: null, paidAmount: null, cancelledReason: null,
  recoverFromDriver: false, recoveredAmount: null, nextStatuses: ["CANCELLED", "NOMINATED", "PAID", "REPRESENTATION"], notes: null, ...o })
let list: unknown[] = []
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><FinesTab /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["FLEET_READ", "FLEET_MANAGE"]); for (const m of [get, post, put]) m.mockReset()
  list = [fine(), fine({ id: "f2", noticeNumber: "N-200", status: "PAID", paidAmount: 500, paidOn: "2026-10-20", amountDueToday: null, urgency: "NONE", dueBy: null, daysLeft: null, nextStatuses: [] })]
  get.mockImplementation((u: string) => u.includes("/vehicles") ? ok(page([{ id: "v1", registration: "CA123456" }])) : u.includes("/drivers") ? ok(page([{ id: "d1", firstName: "Thabo", lastName: "Mokoena" }, { id: "d2", firstName: "Anna", lastName: "Botha" }])) : ok(page(list)))
  post.mockResolvedValue({ data: { data: {} } }); put.mockResolvedValue({ data: { data: {} } })
})
afterEach(cleanup)

describe("fine rules", () => {
  const good = { ...emptyFine(), vehicleId: "v1", noticeNumber: "N1", offence: "Speeding", offenceAt: "2026-10-01T08:30", penalty: "1000", servedOn: "2026-10-05" }
  it("a fine needs the basics", () => {
    expect(fineProblem(emptyFine(), "2026-12-07")).toMatch(/vehicle/)
    expect(fineProblem({ ...good, noticeNumber: " " }, "2026-12-07")).toMatch(/notice number/)
    expect(fineProblem({ ...good, penalty: "0" }, "2026-12-07")).toMatch(/fine amount/)
    expect(fineProblem({ ...good, discounted: "1500" }, "2026-12-07")).toMatch(/discounted/)
    expect(fineProblem({ ...good, servedOn: "2026-09-30" }, "2026-12-07")).toMatch(/before the offence/)
    expect(fineProblem({ ...good, servedOn: "2027-01-01" }, "2026-12-07")).toMatch(/future/)
    expect(fineProblem(good, "2026-12-07")).toBeNull()
  })
  it("builds the request with blanks as null", () => {
    expect(fineBody({ ...good, discounted: "500", authority: " RTIA " })).toMatchObject({ vehicleId: "v1", driverId: null, noticeNumber: "N1", authority: "RTIA", aarto: true, penaltyAmount: 1000, discountedAmount: 500, location: null })
  })
  it("words the time left", () => {
    expect(deadlineText({ dueBy: "x", daysLeft: 0, stage: "INFRINGEMENT_NOTICE" })).toBe("Last day today")
    expect(deadlineText({ dueBy: "x", daysLeft: 1, stage: "INFRINGEMENT_NOTICE" })).toBe("1 day left")
    expect(deadlineText({ dueBy: "x", daysLeft: -3, stage: "INFRINGEMENT_NOTICE" })).toBe("Passed 3 days ago")
    expect(deadlineText({ dueBy: null, daysLeft: null, stage: "ENFORCEMENT_ORDER" })).toMatch(/No time left/)
    expect(urgencyTone("PASSED")).toBe("bad"); expect(urgencyTone("SOON")).toBe("warn"); expect(urgencyTone("NONE")).toBe("none")
  })
  it("offers only the actions that fit", () => {
    expect(actionsFor({ status: "OPEN", aarto: true, stage: "INFRINGEMENT_NOTICE", nextStatuses: ["CANCELLED", "NOMINATED", "PAID", "REPRESENTATION"], driverId: "d1" })).toMatchObject({ nominate: true, pay: true, stage: true, recovery: true })
    expect(actionsFor({ status: "OPEN", aarto: false, stage: "INFRINGEMENT_NOTICE", nextStatuses: ["CANCELLED", "NOMINATED", "PAID", "REPRESENTATION"], driverId: null })).toMatchObject({ stage: false, recovery: false })
    expect(actionsFor({ status: "PAID", aarto: true, stage: "INFRINGEMENT_NOTICE", nextStatuses: [], driverId: "d1" })).toMatchObject({ pay: false, cancel: false, recovery: true })
    expect(nextStages("INFRINGEMENT_NOTICE")).toEqual(["COURTESY_LETTER", "ENFORCEMENT_ORDER"]); expect(nextStages("ENFORCEMENT_ORDER")).toEqual([])
  })
})

describe("fines screen", () => {
  it("lists fines, who was driving, what is owed and the time left", async () => {
    show(); expect(await screen.findByText("N-100")).toBeTruthy()
    expect(screen.getAllByText(/Thabo Mokoena \(from the trip log\)/).length).toBe(2); expect(screen.getByText("5 days left")).toBeTruthy()
    expect(screen.getByText("Discount applies")).toBeTruthy()
    expect(screen.getByLabelText("Owing today").textContent).toMatch(/500,00|500\.00/)
    expect(screen.getByRole("status").textContent).toMatch(/1 fine has 7 days or less left.*N-100/)
  })
  it("captures a fine and leaves the driver to the trip log", async () => {
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Capture a fine" }))
    await screen.findByText(/Capture a fine$/, { selector: "h3" })
    fireEvent.change(screen.getAllByLabelText("Vehicle")[0], { target: { value: "v1" } })
    fireEvent.change(screen.getByLabelText("Notice number *"), { target: { value: "N-300" } })
    fireEvent.change(screen.getByLabelText("What was the offence? *"), { target: { value: "Red light" } })
    fireEvent.change(screen.getByLabelText("When it happened"), { target: { value: "2026-10-01T08:30" } })
    fireEvent.change(screen.getByLabelText("Fine (R) *"), { target: { value: "750" } })
    fireEvent.change(screen.getByLabelText("Notice served on"), { target: { value: "2026-10-05" } })
    fireEvent.click(screen.getByRole("button", { name: "Save fine" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/fines", expect.objectContaining({ vehicleId: "v1", driverId: null, noticeNumber: "N-300", penaltyAmount: 750 }),
      expect.objectContaining({ headers: expect.objectContaining({ "Idempotency-Key": expect.any(String) }) })))
  })
  it("nominates a driver", async () => {
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Open N-100" }))
    fireEvent.click(await screen.findByRole("button", { name: "Nominate driver" }))
    fireEvent.change(screen.getByLabelText("Nominate driver"), { target: { value: "d2" } })
    fireEvent.change(screen.getByLabelText("Nomination reference"), { target: { value: "REF-9" } })
    fireEvent.click(screen.getByRole("button", { name: "Nominate" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/fines/f1/nominate", { driverId: "d2", reference: "REF-9" }))
  })
  it("records a payment, defaulting to what is owed", async () => {
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Open N-100" }))
    fireEvent.click(await screen.findByRole("button", { name: "Record payment" }))
    fireEvent.click(screen.getByRole("button", { name: "Mark as paid" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/fines/f1/pay", { amount: null }))
  })
  it("records a courtesy letter with its fee", async () => {
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Open N-100" }))
    fireEvent.click(await screen.findByRole("button", { name: "Courtesy letter or order received" }))
    fireEvent.change(screen.getByLabelText("Extra fee"), { target: { value: "100" } })
    fireEvent.click(screen.getByRole("button", { name: "Save" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/fines/f1/stage", { stage: "COURTESY_LETTER", fees: 100 }))
  })
  it("cancelling needs a reason", async () => {
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Open N-100" }))
    fireEvent.click(await screen.findByRole("button", { name: "Cancel fine" }))
    const panel = screen.getByLabelText("Actions for N-100")
    expect((within(panel).getAllByRole("button", { name: "Cancel fine" }).pop() as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Cancel reason"), { target: { value: "Wrong vehicle on the notice" } })
    fireEvent.click(within(panel).getAllByRole("button", { name: "Cancel fine" }).pop() as HTMLButtonElement)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/fleet/fines/f1/cancel", { reason: "Wrong vehicle on the notice" }))
  })
  it("shows the server's reason when an action is refused", async () => {
    post.mockRejectedValue({ response: { data: { message: "A fine that is paid cannot become cancelled" } } })
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Open N-100" }))
    fireEvent.click(await screen.findByRole("button", { name: "Record payment" })); fireEvent.click(screen.getByRole("button", { name: "Mark as paid" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/cannot become cancelled/)
  })
  it("marks a fine as recoverable from the driver", async () => {
    show(); await screen.findByText("N-100"); fireEvent.click(screen.getByRole("button", { name: "Open N-100" }))
    fireEvent.click(await screen.findByRole("button", { name: "Recover from driver" }))
    fireEvent.click(screen.getByRole("button", { name: "Mark as recoverable" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/fines/f1/recovery", { recover: true }))
  })
  it("a read-only user sees the fines but no capture or action buttons", async () => {
    perms = new Set(["FLEET_READ"]); show(); expect(await screen.findByText("N-100")).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Capture a fine" })).toBeNull(); expect(screen.queryByRole("button", { name: "Open N-100" })).toBeNull()
  })
})
