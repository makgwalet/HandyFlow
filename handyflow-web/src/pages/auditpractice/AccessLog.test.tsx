// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AccessLogPanel } from "./AccessLogPanel"
import { logDownload } from "./accessLogClient"
import { accessLogText } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const ok = (data: any) => Promise.resolve({ data: { data } })
const row = (o: any = {}) => ({ id: 1, userName: "Thandi Nkosi", engagementReference: "ENG-001", entityType: "WORKPAPER", action: "VIEW", source: "SERVER", at: "2026-12-10T08:00:00Z", ...o })

describe("accessLogText", () => {
  it("words opens and downloads, and marks browser-reported ones", () => {
    expect(accessLogText({ entityType: "WORKPAPER", action: "VIEW", source: "SERVER" })).toBe("Opened a workpaper")
    expect(accessLogText({ entityType: "TIME_REPORT", action: "EXPORT", source: "CLIENT" })).toBe("Downloaded the time and budget report (reported by the browser)")
  })
})

describe("AccessLogPanel", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  afterEach(() => cleanup())

  it("lists entries for one engagement without the engagement column", async () => {
    api.get.mockImplementation(() => ok([row(), row({ id: 2, userName: null, entityType: "INSPECTION_REPORT", action: "EXPORT", source: "CLIENT" })]))
    wrap(<AccessLogPanel engagementId="e1" />)
    await screen.findByText("Thandi Nkosi")
    expect(screen.getByText("Unknown user")).toBeTruthy()
    expect(screen.getByText("Opened a workpaper")).toBeTruthy()
    expect(screen.queryByText("Engagement")).toBeNull()
    expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/access-log", { params: { engagementId: "e1", limit: 100 } })
  })

  it("shows the engagement column for the firm-wide log", async () => {
    api.get.mockImplementation(() => ok([row()]))
    wrap(<AccessLogPanel />)
    await screen.findByText("ENG-001")
    expect(screen.getByText("Engagement")).toBeTruthy()
    expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/access-log", { params: { limit: 100 } })
  })

  it("says so when nothing is recorded, and when it cannot load", async () => {
    api.get.mockImplementation(() => ok([]))
    wrap(<AccessLogPanel />)
    await screen.findByText("Nothing recorded yet.")
    cleanup()
    api.get.mockImplementation(() => Promise.reject(new Error("x")))
    wrap(<AccessLogPanel />)
    await screen.findByText(/Could not load the access log/)
  })
})

describe("logDownload", () => {
  beforeEach(() => Object.values(api).forEach(m => m.mockReset()))
  it("reports the download and never throws when the call fails", async () => {
    api.post.mockImplementation(() => Promise.reject(new Error("down")))
    expect(() => logDownload("TIME_REPORT")).not.toThrow()
    expect(api.post).toHaveBeenCalledWith("/api/v1/audit-practice/access-log/exports", { entityType: "TIME_REPORT", engagementId: null })
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(1))
    api.post.mockImplementation(() => { throw new Error("sync") })
    expect(() => logDownload("INSPECTION_REPORT", "e1")).not.toThrow()
  })
})
