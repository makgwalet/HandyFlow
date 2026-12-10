// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { FileAssemblySection } from "./EngagementFileAssembly"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const B = "/api/v1/audit-practice/engagements/e1/file-assembly"
const ov = (o: any = {}) => ({ engagementStatus: "COMPLETED", workpapers: 10, workpapersLocked: 9, latestReportIssued: "2026-12-10", assembly: null, history: [], ...o })
const asm = { assembledOn: "2026-12-10", retentionUntil: "2033-12-10", note: "Filed in the vault", recordedAt: "2026-12-10T08:00:00Z" }

describe("FileAssemblySection", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("cannot be recorded before the engagement is completed", async () => {
    api.get.mockImplementation(() => ok(ov()))
    wrap(<FileAssemblySection id="e1" status="REPORTING" manage />)
    await screen.findByText(/9 of 10 workpapers locked/)
    expect(screen.getByText(/Not recorded yet/)).toBeTruthy()
    expect(screen.queryByText("Record file as assembled")).toBeNull()
  })

  it("records the assembly with the firm's own retention date", async () => {
    api.get.mockImplementation(() => ok(ov()))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<FileAssemblySection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/9 of 10 workpapers locked/)
    expect((screen.getByText("Record file as assembled") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date assembled"), { target: { value: "2026-12-10" } })
    fireEvent.change(screen.getByLabelText("Keep until"), { target: { value: "2033-12-10" } })
    fireEvent.change(screen.getByLabelText("What was assembled and where it is kept"), { target: { value: "Filed in the vault" } })
    fireEvent.click(screen.getByText("Record file as assembled"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(B, { assembledOn: "2026-12-10", retentionUntil: "2033-12-10", note: "Filed in the vault" }))
  })

  it("extends retention only with a date and a reason, and offers no way to shorten or remove", async () => {
    api.get.mockImplementation(() => ok(ov({ assembly: asm, history: [{ action: "ASSEMBLED", retentionUntil: "2033-12-10", reason: null, at: "2026-12-10T08:00:00Z" }] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<FileAssemblySection id="e1" status="ARCHIVED" manage />)
    await screen.findByText(/Kept until 2033-12-10/)
    expect(screen.queryByText("Record file as assembled")).toBeNull()
    fireEvent.click(screen.getByText("Extend retention"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("New retention date"), { target: { value: "2035-01-01" } })
    fireEvent.change(screen.getByLabelText("Reason for extending"), { target: { value: "Regulator request" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/extend`, { retentionUntil: "2035-01-01", reason: "Regulator request" }))
  })

  it("is read-only without manage rights", async () => {
    api.get.mockImplementation(() => ok(ov({ assembly: asm })))
    wrap(<FileAssemblySection id="e1" status="COMPLETED" manage={false} />)
    await screen.findByText(/Kept until 2033-12-10/)
    expect(screen.queryByText("Extend retention")).toBeNull()
  })

  it("shows how many days are left, and a warning when the keep-until date is under five years", async () => {
    api.get.mockImplementation(() => ok(ov({ assembly: { ...asm, retentionUntil: "2029-12-10" }, deadline: { status: "DUE", dueDate: "2027-02-08", daysLeft: 20 },
      retentionWarning: "This date is earlier than 2031-12-10, five years after the report date. Check it against the IRBA rule and your own policy." })))
    wrap(<FileAssemblySection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/File assembly: Due 2027-02-08 · 20 days left/)
    expect(screen.getByRole("alert").textContent).toMatch(/earlier than 2031-12-10/)
  })

  it("marks an overdue file and says nothing before a report exists", async () => {
    api.get.mockImplementation(() => ok(ov({ deadline: { status: "OVERDUE", dueDate: "2027-02-08", daysLeft: -3 } })))
    const { unmount } = wrap(<FileAssemblySection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/Overdue: was due 2027-02-08 · 3 days ago/)
    unmount(); cleanup()
    api.get.mockImplementation(() => ok(ov({ deadline: { status: "NO_REPORT", dueDate: null, daysLeft: null } })))
    wrap(<FileAssemblySection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/9 of 10 workpapers locked/)
    expect(screen.queryByText(/File assembly:/)).toBeNull()
  })

  it("logs a change made after assembly, with who, what and why, and offers no edit or delete", async () => {
    api.get.mockImplementation(() => ok(ov({ assembly: asm, changes: [{ madeOn: "2026-12-15", madeBy: "A. Smith", description: "Late bank confirmation filed", reason: "Received after assembly", recordedAt: "x" }] })))
    api.post.mockResolvedValue({ data: { data: {} } })
    wrap(<FileAssemblySection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/Late bank confirmation filed · Reason: Received after assembly/)
    fireEvent.click(screen.getByText("Record a change after assembly"))
    expect((screen.getByText("Save") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Date of change"), { target: { value: "2026-12-16" } })
    fireEvent.change(screen.getByLabelText("Who made the change"), { target: { value: "B. Jones" } })
    fireEvent.change(screen.getByLabelText("What was added or changed"), { target: { value: "Signed letter added" } })
    fireEvent.change(screen.getByLabelText("Why it was necessary"), { target: { value: "Client returned it late" } })
    fireEvent.click(screen.getByText("Save"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${B}/changes`, { madeOn: "2026-12-16", madeBy: "B. Jones", description: "Signed letter added", reason: "Client returned it late" }))
    expect(screen.queryByText(/Delete/)).toBeNull()
  })

  it("offers no change log before the file is assembled", async () => {
    api.get.mockImplementation(() => ok(ov()))
    wrap(<FileAssemblySection id="e1" status="COMPLETED" manage />)
    await screen.findByText(/9 of 10 workpapers locked/)
    expect(screen.queryByText("Record a change after assembly")).toBeNull()
  })
})
