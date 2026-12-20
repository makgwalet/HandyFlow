import { afterEach, describe, expect, it, vi } from "vitest"
import { canCompareRenewal, canProveCover } from "./insurance.logic"
import { downloadPdf } from "./pdfDownload"

const get = vi.fn(), saved = vi.fn(), toastError = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
vi.mock("../../api/recipientAccess.client", () => ({ saveBlob: (...a: unknown[]) => saved(...a), filenameFrom: (h?: string) => (h ? "from-header.pdf" : null) }))
vi.mock("../../store/toast.store", () => ({ toast: { error: (m: string) => toastError(m), success: vi.fn() } }))
vi.mock("../../api/projectDocs", () => ({ errorText: async (_e: unknown, f: string) => f }))
afterEach(() => { get.mockReset(); saved.mockReset(); toastError.mockReset() })

describe("pdf helpers", () => {
  it("offers proof of cover only for cover in force", () => {
    const today = new Date(2026, 11, 20)
    expect(canProveCover("ACTIVE", "2026-01-01", "2026-12-31", today)).toBe(true)
    expect(canProveCover("LAPSED", "2026-01-01", "2026-12-31", today)).toBe(false)
    expect(canProveCover("ACTIVE", "2026-12-21", "2027-12-20", today)).toBe(false)
    expect(canProveCover("ACTIVE", "2025-01-01", "2026-12-19", today)).toBe(false)
  })
  it("offers the comparison for renewals", () => {
    expect(canCompareRenewal("ACTIVE", "p0")).toBe(true)
    expect(canCompareRenewal("RENEWED", null)).toBe(true)
    expect(canCompareRenewal("ACTIVE", null)).toBe(false)
  })
  it("saves the file under the server's name", async () => {
    get.mockResolvedValue({ data: new Blob(["x"]), headers: { "content-disposition": "attachment" } })
    await downloadPdf("/x", "fallback.pdf")
    expect(saved).toHaveBeenCalledWith(expect.any(Blob), "from-header.pdf")
  })
  it("shows the server's reason when it refuses", async () => {
    get.mockRejectedValue({ response: { data: new Blob([JSON.stringify({ message: "This policy has no renewal to compare with yet." })]) } })
    await downloadPdf("/x", "fallback.pdf")
    expect(toastError).toHaveBeenCalledWith("This policy has no renewal to compare with yet.")
    expect(saved).not.toHaveBeenCalled()
  })
})
