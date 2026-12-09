// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import HandoverEvidence from "./HandoverEvidence"

const api = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const docs = [{ id: "e1", fileName: "Contract.pdf", evidenceType: "AGREEMENT", fileSizeBytes: 2048 }, { id: "e2", fileName: "Demand.pdf", evidenceType: "DEMAND_LETTER", fileSizeBytes: 500 }]
const handover = (o: any = {}) => ({ id: "h1", status: "DRAFT", agreementType: "OTHER_COMMERCIAL", creditorAuthorityNote: "On file", notes: null, evidenceIds: ["e1"], packageVersion: 0, packageHash: null, ...o })
function mount(h: any, canManage = true) {
  api.get.mockImplementation((url: string) => Promise.resolve(url.endsWith("/package") ? { data: '{"case":{"number":"DC-1"}}', headers: { "x-package-sha256": "abc123" } } : { data: { data: docs } }))
  api.put.mockResolvedValue({ data: {} })
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><HandoverEvidence caseId="c1" handover={h} canManage={canManage} /></QueryClientProvider>)
}

describe("HandoverEvidence", () => {
  beforeEach(() => { api.get.mockReset(); api.put.mockReset() })
  afterEach(() => cleanup())

  it("shows the count and offers choosing only on a draft", () => {
    mount(handover()); expect(screen.getByText("Evidence attached: 1")).toBeTruthy(); expect(screen.getByRole("button", { name: "Choose evidence" })).toBeTruthy()
    cleanup(); mount(handover({ status: "IN_REVIEW" })); expect(screen.queryByRole("button", { name: "Choose evidence" })).toBeNull()
  })
  it("does not offer choosing or the package without manage access", () => {
    mount(handover({ packageVersion: 2 }), false)
    expect(screen.queryByRole("button", { name: "Choose evidence" })).toBeNull(); expect(screen.queryByRole("button", { name: "View package" })).toBeNull()
  })
  it("saves the chosen documents with the draft's other fields unchanged", async () => {
    mount(handover())
    fireEvent.click(screen.getByRole("button", { name: "Choose evidence" }))
    const save = (await screen.findByRole("button", { name: "Save evidence choice" })) as HTMLButtonElement
    await screen.findByLabelText("Demand.pdf")
    expect(save.disabled).toBe(true)
    fireEvent.click(screen.getByLabelText("Demand.pdf"))
    expect(save.disabled).toBe(false)
    fireEvent.click(save)
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/v1/debtcollection/legal-handovers/h1", { agreementType: "OTHER_COMMERCIAL", creditorAuthorityNote: "On file", notes: null, evidenceIds: ["e1", "e2"] }))
  })
  it("leaves out chosen items that are no longer on the case", async () => {
    mount(handover({ evidenceIds: ["e1", "gone"] }))
    fireEvent.click(screen.getByRole("button", { name: "Choose evidence" }))
    expect(await screen.findByText(/no longer on this case and will be left out/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Save evidence choice" }))
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(expect.any(String), expect.objectContaining({ evidenceIds: ["e1"] })))
  })
  it("shows the server's message when saving is refused", async () => {
    mount(handover()); api.put.mockRejectedValueOnce({ response: { data: { message: "Evidence can only be attached from this case's own evidence." } } })
    fireEvent.click(screen.getByRole("button", { name: "Choose evidence" }))
    fireEvent.click(await screen.findByLabelText("Demand.pdf"))
    fireEvent.click(screen.getByRole("button", { name: "Save evidence choice" }))
    expect(await screen.findByText(/own evidence/)).toBeTruthy()
  })
  it("shows the frozen package with its checksum", async () => {
    mount(handover({ status: "IN_REVIEW", packageVersion: 2 }))
    fireEvent.click(screen.getByRole("button", { name: "View package" }))
    expect(await screen.findByLabelText("Handover package")).toBeTruthy()
    expect(screen.getByText(/DC-1/)).toBeTruthy(); expect(screen.getByText(/abc123/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Hide package" }))
    expect(screen.queryByLabelText("Handover package")).toBeNull()
  })
})
