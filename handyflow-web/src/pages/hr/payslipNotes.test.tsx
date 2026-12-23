import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { readFileSync } from "node:fs"
import PayslipNotesPanel from "./PayslipNotesPanel"
import MyPay from "./MyPay"
import { cleanNotes, noteHeading, noteProblem, ownNotesUrl, runNotesUrl, withdrawNoteUrl } from "./payslipNoteText.logic"

const get = vi.fn(), post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: vi.fn() } }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const wrap = (el: JSX.Element) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{el}</QueryClientProvider>)
const slips = [{ employeeId: "e1", employeeName: "Thandi Dube" }, { employeeId: "e2", employeeName: "Sipho Zulu" }]

beforeEach(() => { get.mockReset(); post.mockReset() })
afterEach(cleanup)

describe("note text rules", () => {
  it("needs a few words, at most 300 characters and no identity number", () => {
    expect(noteProblem("abcd")).not.toBeNull()
    expect(noteProblem("abcde")).toBeNull()
    expect(noteProblem("x".repeat(300))).toBeNull()
    expect(noteProblem("x".repeat(301))).not.toBeNull()
    expect(noteProblem("ID 8001015009087 wrong")).toMatch(/identity/)
    expect(noteProblem("ID 800101 5009 087 wrong")).toMatch(/identity/)
  })
  it("uses the pay run and payslip addresses and ignores a bad answer", () => {
    expect(runNotesUrl("r 1")).toBe("/api/v1/hr/pay-runs/r%201/employee-notes")
    expect(withdrawNoteUrl("n1")).toBe("/api/v1/hr/pay-run-notes/n1/withdraw")
    expect(ownNotesUrl("s1")).toBe("/api/v1/hr/me/payslips/s1/notes")
    expect(cleanNotes({ not: "a list" })).toEqual([])
    expect(cleanNotes([{ id: "a", note: "  " }, { id: "b", note: "Hello there" }, null])).toHaveLength(1)
    expect(noteHeading(1)).toBe("1 note from payroll")
    expect(noteHeading(2)).toBe("2 notes from payroll")
  })
})

describe("notes panel for payroll staff", () => {
  it("saves a note for the chosen employee, only when it passes the check", async () => {
    get.mockImplementation(() => ok([]))
    post.mockImplementation(() => ok({}))
    wrap(<PayslipNotesPanel runId="r1" status="PREPARED" slips={slips} points={new Map([["e1", ["paid 12 of 22 working days"]]])} canWrite />)
    fireEvent.click(await screen.findByText(/Notes to employees/))
    const save = screen.getByText("Save note") as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Start from a point"), { target: { value: "paid 12 of 22 working days" } })
    expect((screen.getByLabelText("Note for the employee") as HTMLTextAreaElement).value).toBe("paid 12 of 22 working days")
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/hr/pay-runs/r1/employee-notes", { employeeId: "e1", note: "paid 12 of 22 working days" }))
  })
  it("offers points only for the chosen person and never saves anything by itself", async () => {
    get.mockImplementation(() => ok([]))
    wrap(<PayslipNotesPanel runId="r1" status="PREPARED" slips={slips} points={new Map([["e1", ["a point"]]])} canWrite />)
    fireEvent.click(await screen.findByText(/Notes to employees/))
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e2" } })
    expect(screen.queryByLabelText("Start from a point")).toBeNull()
    expect(post).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e1" } })
    fireEvent.change(screen.getByLabelText("Note for the employee"), { target: { value: "Words for Thandi only" } })
    fireEvent.change(screen.getByLabelText("Employee"), { target: { value: "e2" } })
    expect((screen.getByLabelText("Note for the employee") as HTMLTextAreaElement).value).toBe("")
  })
  it("withdraws a note and shows a withdrawn one as withdrawn", async () => {
    get.mockImplementation(() => ok([{ id: "n1", employeeId: "e1", note: "First note here", createdAt: "x", withdrawnAt: null }, { id: "n2", employeeId: "e2", note: "Old note here", createdAt: "x", withdrawnAt: "y" }]))
    post.mockImplementation(() => ok("WITHDRAWN"))
    wrap(<PayslipNotesPanel runId="r1" status="FINALISED" slips={slips} points={undefined} canWrite />)
    fireEvent.click(await screen.findByText(/Notes to employees/))
    expect(await screen.findByText(/Old note here \(withdrawn\)/)).toBeTruthy()
    expect(screen.getAllByText("Withdraw")).toHaveLength(1)
    fireEvent.click(screen.getByText("Withdraw"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/hr/pay-run-notes/n1/withdraw"))
  })
  it("shows nothing to someone who cannot write when there are no notes, and nothing on a cancelled run", async () => {
    get.mockImplementation(() => ok([]))
    const a = wrap(<PayslipNotesPanel runId="r1" status="PREPARED" slips={slips} points={undefined} canWrite={false} />)
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(a.container.textContent).toBe("")
    cleanup()
    const b = wrap(<PayslipNotesPanel runId="r1" status="CANCELLED" slips={slips} points={undefined} canWrite />)
    expect(b.container.textContent).toBe("")
  })
  it("is mounted on each run's payslip list for people who may prepare", () => {
    const src = readFileSync(`${process.cwd()}/src/pages/hr/PayrollTab.tsx`, "utf8")
    expect(src).toContain("<PayslipNotesPanel runId={run.id} status={run.status} slips={payslips as any[]} points={personPoints} canWrite={rights.prepare} />")
  })
})

describe("My pay shows only the notes written for the person", () => {
  const ME = { linked: true, employeeId: "e1", fullName: "T", employeeNumber: "1", jobTitle: null, reason: null }
  const slip = { id: "s1", payRunNumber: "PR-2026-11", taxYear: 2027, createdAt: "2026-11-25T08:00:00Z", grossSalary: 1, totalEarnings: 1, totalDeductions: 0, netPay: 1, payeAmount: 0, uifEmployee: 0 }
  it("lists the notes under the payslip they belong to", async () => {
    get.mockImplementation((url: string) => url.endsWith("/me") ? ok(ME) : url.endsWith("/notes") ? ok([{ id: "n1", note: "Overtime comes next month", createdAt: "x" }]) : ok([slip]))
    wrap(<MyPay />)
    expect(await screen.findByText("Overtime comes next month")).toBeTruthy()
    expect(screen.getByText("1 note from payroll")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/hr/me/payslips/s1/notes")
  })
  it("shows nothing extra when there are none", async () => {
    get.mockImplementation((url: string) => url.endsWith("/me") ? ok(ME) : url.endsWith("/notes") ? ok([]) : ok([slip]))
    wrap(<MyPay />)
    await screen.findByText("Payslip PR-2026-11")
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/hr/me/payslips/s1/notes"))
    expect(screen.queryByText(/note from payroll|notes from payroll/)).toBeNull()
  })
})
