// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import MethodologyTab from "./MethodologyTab"
import { publishReadiness, assertionLabel, testTypeLabel } from "./auditPractice.logic"

const perm = vi.hoisted(() => ({ manage: true }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => perm.manage }))
const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })

const row = (over: any = {}) => ({ id: "m1", kind: "PROGRAMME", name: "Revenue", description: null, publishedVersion: null, hasDraft: true, ...over })
const proc = { id: "p1", seq: 1, title: "Agree to ledger", objective: null, assertion: "ACCURACY", testType: "RECALCULATION" }
const detail = (over: any = {}) => ({ template: row(), versions: [{ id: "v1", version: 1, status: "DRAFT", body: null, createdBy: "u1", publishedAt: null, procedures: [proc] }], ...over })
function wire(d: any) {
  api.get.mockImplementation((u: string) => u.endsWith("/methodology") ? ok([d.template]) : ok(d))
  api.post.mockResolvedValue({ data: {} }); api.put.mockResolvedValue({ data: {} }); api.delete.mockResolvedValue({ data: {} })
}

describe("methodology helpers", () => {
  it("says what a draft still needs", () => {
    expect(publishReadiness("PROGRAMME", 0, null)).toMatch(/at least one procedure/)
    expect(publishReadiness("PROGRAMME", 2, null)).toBeNull()
    expect(publishReadiness("WORKPAPER", 0, " ")).toMatch(/template text/)
    expect(publishReadiness("WORKPAPER", 0, "Layout")).toBeNull()
    expect(assertionLabel("CUT_OFF")).toBe("Cut-off")
    expect(testTypeLabel("REPERFORMANCE")).toBe("Reperformance")
    expect(assertionLabel(null)).toBe("")
  })
})

describe("MethodologyTab", () => {
  beforeEach(() => { perm.manage = true; api.get.mockReset(); api.post.mockReset(); api.put.mockReset(); api.delete.mockReset() })
  afterEach(() => cleanup())

  it("says the library is empty and adds a template", async () => {
    api.get.mockImplementation(() => ok([])); api.post.mockResolvedValue({ data: { data: detail() } })
    wrap(<MethodologyTab />)
    expect(await screen.findByText("No templates yet.")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Template name"), { target: { value: "Revenue" } })
    fireEvent.click(screen.getByText("Add template"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/methodology", { kind: "PROGRAMME", name: "Revenue" }))
  })

  it("shows the state of each template", async () => {
    api.get.mockImplementation(() => ok([row({ publishedVersion: 2, hasDraft: false }), row({ id: "m2", kind: "WORKPAPER", name: "Lead schedule", publishedVersion: null, hasDraft: true })]))
    wrap(<MethodologyTab />)
    expect(await screen.findByText(/version 2 published/)).toBeTruthy()
    expect(screen.getByText(/not published yet · draft in progress/)).toBeTruthy()
  })

  it("adds a procedure to a draft and publishes it, showing the server's refusal", async () => {
    wire(detail())
    wrap(<MethodologyTab />)
    fireEvent.click(await screen.findByText("Open"))
    expect(await screen.findByText(/Agree to ledger · Accuracy · Recalculation/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Procedure title"), { target: { value: "Cut-off test" } })
    fireEvent.change(screen.getByLabelText("Assertion"), { target: { value: "CUT_OFF" } })
    fireEvent.click(screen.getByText("Add procedure"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/methodology/m1/versions/v1/procedures", { title: "Cut-off test", objective: "", assertion: "CUT_OFF", testType: "" }))
    api.post.mockRejectedValue({ response: { data: { message: "Someone other than the person who asked must decide" } } })
    fireEvent.click(screen.getByText("Publish (a second person)"))
    expect(await screen.findByText(/Someone other than the person who asked/)).toBeTruthy()
  })

  it("offers no editing of a published version, only a new one", async () => {
    wire(detail({ template: row({ publishedVersion: 1, hasDraft: false }), versions: [{ id: "v1", version: 1, status: "PUBLISHED", body: null, createdBy: "u1", publishedAt: "2026-12-09T10:00:00Z", procedures: [proc] }] }))
    wrap(<MethodologyTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/Version 1/)
    expect(screen.queryByText("Add procedure")).toBeNull()
    expect(screen.queryByText("Remove")).toBeNull()
    expect(screen.queryByText("Publish (a second person)")).toBeNull()
    fireEvent.click(screen.getByText("Start a new version from the latest"))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/methodology/m1/versions", {}))
  })

  it("saves the text of a workpaper template draft", async () => {
    wire(detail({ template: row({ kind: "WORKPAPER", name: "Lead schedule" }), versions: [{ id: "v1", version: 1, status: "DRAFT", body: "Layout", createdBy: "u1", publishedAt: null, procedures: [] }] }))
    wrap(<MethodologyTab />)
    fireEvent.click(await screen.findByText("Open"))
    fireEvent.change(await screen.findByLabelText("Template text"), { target: { value: "Layout v2" } })
    fireEvent.click(screen.getByText("Save text"))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/audit-practice/methodology/m1/versions/v1/body", { body: "Layout v2" }))
  })

  it("is read-only for someone who cannot manage", async () => {
    perm.manage = false
    wire(detail())
    wrap(<MethodologyTab />)
    fireEvent.click(await screen.findByText("Open"))
    await screen.findByText(/Version 1/)
    expect(screen.queryByText("Add procedure")).toBeNull()
    expect(screen.queryByText("Publish (a second person)")).toBeNull()
    expect(screen.queryByText("Start a new version from the latest")).toBeNull()
  })

  it("adds the starter drafts and says they are unreviewed", async () => {
    perm.manage = true
    wire(detail())
    api.post.mockResolvedValue({ data: { data: { added: 11, skipped: 0 } } })
    wrap(<MethodologyTab />)
    expect((await screen.findAllByText(/Nobody qualified has reviewed/)).length).toBeGreaterThan(0)
    fireEvent.click(screen.getByRole("button", { name: "Add starter drafts" }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/methodology/starters", {}))
    await screen.findByText(/Added 11 starter draft/)
  })

  it("hides the starter button from someone who cannot manage", async () => {
    perm.manage = false
    wire(detail())
    wrap(<MethodologyTab />)
    await screen.findByText("Methodology")
    expect(screen.queryByRole("button", { name: "Add starter drafts" })).toBeNull()
    perm.manage = true
  })
})
