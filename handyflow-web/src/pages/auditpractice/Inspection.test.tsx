// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import InspectionTab from "./InspectionTab"
import { inspectionCsv } from "./auditPractice.logic"

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const row = (o: any = {}) => ({ id: "e1", reference: "AUD-001", name: "Acme, FY26", status: "FIELDWORK", workpapers: 10, workpapersLocked: 7, reviewNotesNotCleared: 2, misstatementsUnresolved: 1, misstatementsUncorrected: 3,
  checklistItemsOpen: 4, qualityReviewSignedOff: false, representationStatus: "RECEIVED", reportIssued: null, fileAssembled: null, retainUntil: null, ...o })
const firm = { activeRisks: 5, activeRisksWithoutResponse: 1, activeResponses: 8, activeResponsesNeverChecked: 2, latestCheck: "2026-12-01", deficienciesNotClosed: 3, deficienciesClosed: 4 }

describe("inspectionCsv", () => {
  it("writes a header and one quoted line per engagement", () => {
    const lines = inspectionCsv([row()]).split("\n")
    expect(lines.length).toBe(2)
    expect(lines[0].startsWith("Reference,Engagement,Status")).toBe(true)
    expect(lines[1]).toBe('AUD-001,"Acme, FY26",FIELDWORK,10,7,2,1,3,4,no,RECEIVED,,,,,,0')
  })
})

describe("InspectionTab", () => {
  beforeEach(() => api.get.mockReset())
  afterEach(() => cleanup())

  it("shows counts without scoring or concluding", async () => {
    api.get.mockImplementation(async (u: string) => String(u).includes("trends") ? { data: { data: {} } } : { data: { data: { firm, engagements: [row()] } } })
    wrap(<InspectionTab />)
    await screen.findByText(/5 active risks, 1 without an active response/)
    expect(screen.getByText(/latest check 2026-12-01/)).toBeTruthy()
    expect(screen.getByText("7 of 10")).toBeTruthy()
    expect(screen.getByText("not signed off")).toBeTruthy()
    expect(screen.getByText("Download as CSV")).toBeTruthy()
    expect(screen.getByText(/nothing is scored/)).toBeTruthy()
  })

  it("handles a firm with no engagements and no checks", async () => {
    api.get.mockImplementation(async (u: string) => String(u).includes("trends") ? { data: { data: {} } } : { data: { data: { firm: { ...firm, latestCheck: null }, engagements: [] } } })
    wrap(<InspectionTab />)
    await screen.findByText("No engagements yet.")
    expect(screen.getByText(/latest check none recorded/)).toBeTruthy()
    expect(screen.queryByText("Download as CSV")).toBeNull()
  })

  it("shows month-by-month counts with totals and no target", async () => {
    const trends = { months: ["2026-11", "2026-12"], series: [{ key: "reports", label: "Reports issued", values: [2, 3] }, { key: "checks", label: "Quality checks done", values: [0, 1] }], hours: [10.5, 4] }
    api.get.mockImplementation(async (u: string) => String(u).includes("trends") ? { data: { data: trends } } : { data: { data: { firm, engagements: [] } } })
    wrap(<InspectionTab />)
    await screen.findByText("Reports issued")
    expect(screen.getByText("Quality checks done")).toBeTruthy()
    expect(screen.getByText("5")).toBeTruthy()
    expect(screen.getByText("Hours logged")).toBeTruthy()
    expect(screen.getByText("14.5")).toBeTruthy()
    expect(screen.getByText(/no target is set here/)).toBeTruthy()
    expect(api.get).toHaveBeenCalledWith("/api/v1/audit-practice/inspection/trends?months=12")
  })

  it("shows the assembly due date and status in the table", async () => {
    api.get.mockImplementation(async (u: string) => String(u).includes("trends") ? { data: { data: {} } }
      : { data: { data: { firm, engagements: [row({ reportIssued: "2026-12-10", assemblyDue: "2027-02-08", assemblyStatus: "OVERDUE" })] } } })
    wrap(<InspectionTab />)
    await screen.findByText("2027-02-08 · Overdue")
  })
})
