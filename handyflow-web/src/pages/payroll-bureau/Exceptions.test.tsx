// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const getExceptions = vi.fn(), explainException = vi.fn(), reopenException = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({
  payrollBureauApi: {
    getExceptions: () => getExceptions(), explainException: (...a: unknown[]) => explainException(...a), reopenException: (...a: unknown[]) => reopenException(...a),
  },
}))
import { BureauExceptionsPage } from "./Exceptions"
import { filterExceptions, consultantsOf, reasonProblem } from "./exceptionHelpers"
import type { ExceptionItem } from "../../types/payExceptions.types"

const item = (o: Partial<ExceptionItem> = {}): ExceptionItem => ({
  id: "e1", runId: "r1", runNumber: "PR-001", runStatus: "DRAFT", payDate: "2026-12-25", clientId: "c1", clientName: "Acme",
  consultantUserId: "u1", consultantName: "Thandi Nkosi", severity: "WARN", code: "NO_EMAIL", employeeId: "emp1", employeeName: "Sipho",
  message: "Sipho has no email address.", status: "OPEN", note: null, explainedByName: null, explainedAt: null, firstSeenAt: "2026-11-26T08:00:00Z", ...o,
})
const ws = (items: ExceptionItem[]) => ({ blocking: items.filter(i => i.severity === "BLOCK").length, open: items.filter(i => i.severity === "WARN" && i.status === "OPEN").length, explained: items.filter(i => i.status === "EXPLAINED").length, items })

beforeEach(() => { getExceptions.mockReset(); explainException.mockReset(); reopenException.mockReset() })
afterEach(cleanup)

describe("helpers", () => {
  it("needs a reason of a few words", () => {
    expect(reasonProblem("ok")).not.toBeNull(); expect(reasonProblem("   ok ")).not.toBeNull(); expect(reasonProblem("Paid in cash")).toBeNull()
  })
  it("filters by status and consultant", () => {
    const items = [item(), item({ id: "e2", status: "EXPLAINED" }), item({ id: "e3", severity: "BLOCK" }), item({ id: "e4", consultantUserId: null, consultantName: null })]
    expect(filterExceptions(items, "attention", "all").map(i => i.id)).toEqual(["e1", "e3", "e4"])
    expect(filterExceptions(items, "explained", "all").map(i => i.id)).toEqual(["e2"])
    expect(filterExceptions(items, "all", "u1").map(i => i.id)).toEqual(["e1", "e2", "e3"])
    expect(filterExceptions(items, "all", "none").map(i => i.id)).toEqual(["e4"])
  })
  it("lists each consultant once", () => { expect(consultantsOf([item(), item({ id: "e2" })])).toEqual([{ id: "u1", name: "Thandi Nkosi" }]) })
})

describe("BureauExceptionsPage", () => {
  it("shows the counts and problems", async () => {
    getExceptions.mockResolvedValue(ws([item(), item({ id: "e3", severity: "BLOCK", message: "Another run covers these days." })]))
    render(<BureauExceptionsPage go={vi.fn()} />)
    expect(await screen.findByText("Sipho has no email address.")).toBeTruthy()
    expect(screen.getByText("Another run covers these days.")).toBeTruthy()
    expect(screen.getByText("Must fix")).toBeTruthy()
  })
  it("offers no explain button on a blocking problem", async () => {
    getExceptions.mockResolvedValue(ws([item({ severity: "BLOCK" })]))
    render(<BureauExceptionsPage go={vi.fn()} />)
    await screen.findByText("Sipho has no email address.")
    expect(screen.queryByText("Explain")).toBeNull()
  })
  it("saves a reason only once it is long enough, then reloads", async () => {
    getExceptions.mockResolvedValue(ws([item()]))
    explainException.mockResolvedValue(item({ status: "EXPLAINED" }))
    render(<BureauExceptionsPage go={vi.fn()} />)
    fireEvent.click(await screen.findByText("Explain"))
    const save = screen.getByText("Save reason") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Pays by cash" } })
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(explainException).toHaveBeenCalledWith("e1", "Pays by cash"))
    await waitFor(() => expect(getExceptions).toHaveBeenCalledTimes(2))
  })
  it("shows the server's reason when saving fails", async () => {
    getExceptions.mockResolvedValue(ws([item()]))
    explainException.mockRejectedValue({ response: { data: { message: "This has already been fixed." } } })
    render(<BureauExceptionsPage go={vi.fn()} />)
    fireEvent.click(await screen.findByText("Explain"))
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Pays by cash" } })
    fireEvent.click(screen.getByText("Save reason"))
    expect(await screen.findByText("This has already been fixed.")).toBeTruthy()
  })
  it("shows an explanation with who gave it, and can reopen it", async () => {
    getExceptions.mockResolvedValue(ws([item({ status: "EXPLAINED", note: "Pays by cash", explainedByName: "Thandi Nkosi" })]))
    reopenException.mockResolvedValue(item())
    render(<BureauExceptionsPage go={vi.fn()} />)
    fireEvent.change(await screen.findByLabelText("Show"), { target: { value: "explained" } })
    expect(screen.getByText(/Pays by cash/)).toBeTruthy()
    fireEvent.click(screen.getByText("Reopen"))
    await waitFor(() => expect(reopenException).toHaveBeenCalledWith("e1"))
  })
  it("opens the client on its pay runs", async () => {
    getExceptions.mockResolvedValue(ws([item()]))
    const go = vi.fn()
    render(<BureauExceptionsPage go={go} />)
    fireEvent.click(await screen.findByText("Open client"))
    expect(go).toHaveBeenCalledWith("clients", "c1", "payruns")
  })
  it("says so when there is nothing", async () => {
    getExceptions.mockResolvedValue(ws([]))
    render(<BureauExceptionsPage go={vi.fn()} />)
    expect(await screen.findByText(/Every open run is clear/)).toBeTruthy()
  })
  it("shows a load error", async () => {
    getExceptions.mockRejectedValue({ response: { data: { message: "No access" } } })
    render(<BureauExceptionsPage go={vi.fn()} />)
    expect(await screen.findByText("No access")).toBeTruthy()
  })
})
