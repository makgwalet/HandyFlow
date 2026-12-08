import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AccidentCase, { type CaseAccident } from "./AccidentCase"
import { claimBody, claimChoices, claimFormOf, claimProblem, evidenceProblem, fileSize, repairBody, repairFormOf, repairProblem } from "./accidentCase.logic"

const get = vi.fn(), post = vi.fn(), put = vi.fn(), del = vi.fn()
type Args = unknown[]
let perms = new Set<string>()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: Args) => get(...a), post: (...a: Args) => post(...a), put: (...a: Args) => put(...a), delete: (...a: Args) => del(...a) } }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => perms.has(p) }))
const ok = (d: unknown) => Promise.resolve({ data: { data: d } })
const accident = (o: Partial<CaseAccident> = {}): CaseAccident => ({ id: "a1", referenceNumber: "ACC-2026-00021", occurredAt: "2026-10-01T08:00:00Z", status: "IN_REPAIR", claimStatus: null, claimNumber: null, evidenceCount: 1, ...o })
const files = [{ id: "e1", type: "PHOTO", description: "Rear bumper", fileName: "bumper.jpg", sizeBytes: 2048, uploadedAt: "2026-10-02T08:00:00Z" }]
const changed = vi.fn(), close = vi.fn()
const show = (a = accident(), canManage = true) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AccidentCase accident={a} canManage={canManage} onClose={close} onChanged={changed} /></QueryClientProvider>)

beforeEach(() => {
  perms = new Set(["FLEET_READ", "FLEET_MANAGE"])
  for (const m of [get, post, put, del, changed, close]) m.mockReset()
  get.mockImplementation(() => ok(files)); put.mockResolvedValue({ data: { data: {} } }); post.mockResolvedValue({ data: { data: {} } }); del.mockResolvedValue({ data: {} })
})
afterEach(cleanup)

describe("claim rules", () => {
  it("offers only the steps the server allows", () => {
    expect(claimChoices(null)).toEqual(["NOT_CLAIMED", "SUBMITTED"])
    expect(claimChoices("APPROVED")).toEqual(["APPROVED", "SETTLED", "REJECTED"])
    expect(claimChoices("SETTLED")).toEqual(["SETTLED"])
  })
  it("a lodged claim needs an insurer, a settled one needs an amount and a sensible date", () => {
    const f = { ...claimFormOf(accident()), status: "SUBMITTED" }
    expect(claimProblem(f)).toMatch(/insurer/)
    expect(claimProblem({ ...f, insurer: "Santam" })).toBeNull()
    expect(claimProblem({ ...f, insurer: "Santam", status: "SETTLED" })).toMatch(/settlement amount/)
    expect(claimProblem({ ...f, insurer: "Santam", status: "SETTLED", settlementAmount: "5000", submittedAt: "2026-10-05", settledAt: "2026-10-01" })).toMatch(/before/)
    expect(claimProblem({ ...claimFormOf(accident()), excess: "-5" })).toMatch(/excess/)
  })
  it("sends blanks as null and amounts as numbers", () => {
    expect(claimBody({ ...claimFormOf(accident()), status: "SUBMITTED", insurer: " Santam ", excess: "2500" })).toMatchObject({ status: "SUBMITTED", insurer: "Santam", claimNumber: null, excess: 2500, settlementAmount: null })
  })
})

describe("repair and file rules", () => {
  it("the vehicle cannot be back in service before the accident", () => {
    const f = { ...repairFormOf(accident()), returnedToServiceAt: "2026-09-30" }
    expect(repairProblem(f, "2026-10-01")).toMatch(/before/)
    expect(repairProblem({ ...f, returnedToServiceAt: "2026-10-09" }, "2026-10-01")).toBeNull()
    expect(repairProblem({ ...f, repairCost: "-1" }, "2026-10-01")).toMatch(/cost/)
    expect(repairBody({ repairer: " ", repairCost: "1200.5", returnedToServiceAt: "" })).toEqual({ repairer: null, repairCost: 1200.5, returnedToServiceAt: null })
  })
  it("refuses no file, a full case and an oversize file", () => {
    expect(evidenceProblem(null, 0)).toMatch(/Choose/)
    expect(evidenceProblem(new File(["x"], "a.pdf"), 50)).toMatch(/50/)
    expect(evidenceProblem({ size: 16 * 1024 * 1024 } as File, 0)).toMatch(/15 MB/)
    expect(evidenceProblem(new File(["x"], "a.pdf"), 3)).toBeNull()
    expect(fileSize(2048)).toBe("2 KB"); expect(fileSize(3 * 1048576)).toBe("3.0 MB")
  })
})

describe("case panel", () => {
  it("saves the claim", async () => {
    show()
    fireEvent.change(screen.getByLabelText("Claim status"), { target: { value: "SUBMITTED" } })
    expect(screen.getByText(/Enter the insurer/)).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Insurer"), { target: { value: "Santam" } })
    fireEvent.change(screen.getByLabelText("Claim number"), { target: { value: "CL-99" } })
    fireEvent.click(screen.getByRole("button", { name: "Save claim" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/accidents/a1/claim", expect.objectContaining({ status: "SUBMITTED", insurer: "Santam", claimNumber: "CL-99" })))
    await waitFor(() => expect(changed).toHaveBeenCalled())
    expect(await screen.findByText("Claim saved.")).toBeTruthy()
  })
  it("shows the server's reason when a claim is refused", async () => {
    put.mockRejectedValue({ response: { data: { message: "Cannot change claim status from NOT_CLAIMED to SETTLED" } } })
    show(); fireEvent.change(screen.getByLabelText("Insurer"), { target: { value: "Santam" } })
    fireEvent.click(screen.getByRole("button", { name: "Save claim" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/Cannot change claim status/)
  })
  it("saves the repair", async () => {
    show()
    fireEvent.change(screen.getByLabelText("Repairer"), { target: { value: "Midrand Panelbeaters" } })
    fireEvent.change(screen.getByLabelText("Repair cost"), { target: { value: "18500" } })
    fireEvent.click(screen.getByRole("button", { name: "Save repair" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/fleet/accidents/a1/repair", { repairer: "Midrand Panelbeaters", repairCost: 18500, returnedToServiceAt: null }))
  })
  it("lists files and downloads one", async () => {
    URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn()
    get.mockImplementation((u: string) => u.endsWith("/download") ? Promise.resolve({ data: new Blob(["x"]) }) : ok(files))
    show(); expect(await screen.findByText("bumper.jpg")).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Download bumper.jpg" }))
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/fleet/accidents/a1/evidence/e1/download", { responseType: "blob" }))
  })
  it("attaches a file with its type and note", async () => {
    show(); await screen.findByText("bumper.jpg")
    fireEvent.change(screen.getByLabelText("File type"), { target: { value: "POLICE_REPORT" } })
    fireEvent.change(screen.getByLabelText("File note"), { target: { value: "SAPS statement" } })
    fireEvent.change(screen.getByLabelText("Choose file"), { target: { files: [new File(["pdf"], "saps.pdf", { type: "application/pdf" })] } })
    fireEvent.click(screen.getByRole("button", { name: "Attach file" }))
    await waitFor(() => expect(post).toHaveBeenCalled())
    const [url, body] = post.mock.calls[0] as [string, FormData]
    expect(url).toBe("/api/v1/fleet/accidents/a1/evidence")
    expect(body.get("type")).toBe("POLICE_REPORT"); expect(body.get("description")).toBe("SAPS statement"); expect((body.get("file") as File).name).toBe("saps.pdf")
  })
  it("only an admin can remove a file, after confirming", async () => {
    show(); await screen.findByText("bumper.jpg"); expect(screen.queryByRole("button", { name: "Remove bumper.jpg" })).toBeNull(); cleanup()
    perms.add("FLEET_ADMIN"); vi.spyOn(window, "confirm").mockReturnValue(true); show(); await screen.findByText("bumper.jpg")
    fireEvent.click(screen.getByRole("button", { name: "Remove bumper.jpg" }))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/fleet/accidents/a1/evidence/e1"))
  })
  it("a closed case is read-only for claim and repair but still takes files", async () => {
    show(accident({ status: "CLOSED" })); await screen.findByText("bumper.jpg")
    expect(screen.getByText(/This case is closed/)).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Save claim" })).toBeNull(); expect(screen.queryByRole("button", { name: "Save repair" })).toBeNull()
    expect(screen.getByRole("button", { name: "Attach file" })).toBeTruthy()
  })
  it("a read-only user sees the case without any save or attach buttons", async () => {
    show(accident(), false); await screen.findByText("bumper.jpg")
    expect(screen.queryByRole("button", { name: "Save claim" })).toBeNull(); expect(screen.queryByRole("button", { name: "Attach file" })).toBeNull()
    expect(screen.getByRole("button", { name: "Download bumper.jpg" })).toBeTruthy()
  })
})
