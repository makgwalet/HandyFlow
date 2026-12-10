// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { EvidenceFileList } from "./EvidenceFiles"
import { attachProblem, fileSizeText, shortHash } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
const file = (o: any = {}) => ({ id: "f1", evidenceId: "ev1", version: 1, fileName: "bank.pdf", sizeBytes: 2048, sha256: SHA, uploadedByName: "Thandi Nkosi", uploadedAt: "2026-12-10T08:00:00Z", ...o })

describe("helpers", () => {
  it("sizes, hashes and pre-checks", () => {
    expect(fileSizeText(500)).toBe("500 B"); expect(fileSizeText(2048)).toBe("2 KB"); expect(fileSizeText(3 * 1024 * 1024)).toBe("3.0 MB")
    expect(shortHash(SHA)).toBe("ba7816bf8f01")
    expect(attachProblem("a.pdf", 10)).toBeNull()
    expect(attachProblem("a.exe", 10)).toMatch(/PDF/)
    expect(attachProblem("a.pdf", 0)).toMatch(/empty/)
    expect(attachProblem("a.pdf", 11 * 1024 * 1024)).toMatch(/10 MB/)
  })
})

describe("EvidenceFileList", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); (URL as any).createObjectURL = vi.fn(() => "blob:x"); (URL as any).revokeObjectURL = vi.fn() })
  afterEach(() => cleanup())

  it("lists versions of this evidence only, with the fingerprint", () => {
    wrap(<EvidenceFileList engagementId="e1" evidenceId="ev1" canAttach={false} files={[file(), file({ id: "f2", version: 2 }), file({ id: "f3", evidenceId: "other" })]} />)
    expect(screen.getAllByText(/SHA-256 ba7816bf8f01/).length).toBe(2)
    expect(screen.getByText("Download version 2 of bank.pdf")).toBeTruthy()
    expect(screen.queryByText("Attach a file")).toBeNull()
  })

  it("renders nothing when there is nothing and nothing can be attached", () => {
    const { container } = wrap(<EvidenceFileList engagementId="e1" evidenceId="ev1" canAttach={false} files={[]} />)
    expect(container.textContent).toBe("")
  })

  it("refuses a wrong file type before sending it", () => {
    wrap(<EvidenceFileList engagementId="e1" evidenceId="ev1" canAttach files={[]} />)
    fireEvent.change(screen.getByLabelText("Attach a file", { selector: "input" }), { target: { files: [new File(["x"], "tool.exe")] } })
    expect(screen.getByRole("alert").textContent).toMatch(/PDF/)
    expect(api.post).not.toHaveBeenCalled()
  })

  it("sends a good file with the evidence id", async () => {
    api.post.mockResolvedValue({ data: { data: file() } })
    wrap(<EvidenceFileList engagementId="e1" evidenceId="ev1" canAttach files={[file()]} />)
    expect(screen.getByText("Attach a new version")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Attach a file", { selector: "input" }), { target: { files: [new File(["abc"], "next.pdf")] } })
    await waitFor(() => expect(api.post).toHaveBeenCalled())
    const [url, body] = api.post.mock.calls[0]
    expect(url).toBe("/api/v1/audit-practice/engagements/e1/evidence-files")
    expect((body as FormData).get("evidenceId")).toBe("ev1")
  })

  it("explains a refused download that failed the fingerprint check", async () => {
    api.get.mockRejectedValue({ response: { status: 409 } })
    wrap(<EvidenceFileList engagementId="e1" evidenceId="ev1" canAttach={false} files={[file()]} />)
    fireEvent.click(screen.getByText("Download version 1 of bank.pdf"))
    await screen.findByText(/no longer matches the fingerprint/)
    expect(URL.createObjectURL).not.toHaveBeenCalled()
  })

  it("downloads as a blob from the file's own address", async () => {
    api.get.mockResolvedValue({ data: new Blob(["abc"]) })
    wrap(<EvidenceFileList engagementId="e1" evidenceId="ev1" canAttach={false} files={[file()]} />)
    fireEvent.click(screen.getByText("Download version 1 of bank.pdf"))
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalled())
    expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/evidence-files/f1/download", { responseType: "blob" })
  })
})
