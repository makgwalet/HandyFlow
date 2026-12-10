// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { EngagementExport } from "./EngagementExport"
import { accessLogText } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

describe("EngagementExport", () => {
  beforeEach(() => { Object.values(api).forEach(m => m.mockReset()); (URL as any).createObjectURL = vi.fn(() => "blob:x"); (URL as any).revokeObjectURL = vi.fn() })
  afterEach(() => cleanup())

  it("asks for the zip as a blob and saves it", async () => {
    api.get.mockResolvedValue({ data: new Blob(["zip"]) })
    wrap(<EngagementExport id="e1" reference="ENG-001" />)
    fireEvent.click(screen.getByText("Download engagement file (zip)"))
    await waitFor(() => expect(URL.createObjectURL).toHaveBeenCalled())
    expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/engagements/e1/export", { responseType: "blob" })
  })

  it("says nothing was downloaded when the server refuses", async () => {
    api.get.mockRejectedValue(new Error("403"))
    wrap(<EngagementExport id="e1" />)
    fireEvent.click(screen.getByText("Download engagement file (zip)"))
    await screen.findByText(/Nothing was downloaded/)
    expect(URL.createObjectURL).not.toHaveBeenCalled()
  })

  it("words the server-recorded export in the log", () => {
    expect(accessLogText({ entityType: "ENGAGEMENT_FILE", action: "EXPORT", source: "SERVER" })).toBe("Downloaded the engagement file (zip)")
  })
})
