// Bank import, debit order and screening screens render with sample data.
import { describe, it, expect, vi, afterEach, beforeEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => { const k = Object.keys(data).find(x => url.includes(x)); return { status: 200, data: { data: k ? data[k] : [] } } }),
    post: vi.fn(async () => ({ status: 200, data: {} })), put: vi.fn(async () => ({ status: 200, data: {} })),
  },
}))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))
vi.mock("./LeasePicker", () => ({ default: () => <div>lease picker</div> }))

import CollectionsTab from "./CollectionsTab"
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k] })

describe("collections", () => {
  it("shows a matched bank line with post button and a sure match pill", async () => {
    data["/bank-lines"] = [{ id: "b1", importId: "i", lineNo: 2, date: "2026-12-01", description: "EFT THANDI", reference: "1A", amount: 8500, status: "MATCHED", leaseId: "l", lessee: "Thandi", unit: "1A", confidence: "HIGH" }]
    wrap(<CollectionsTab part="bank" />)
    await waitFor(() => expect(screen.getByText("EFT THANDI")).toBeTruthy())
    expect(screen.getByText("Post")).toBeTruthy(); expect(screen.getByText("Sure")).toBeTruthy()
    expect(screen.getByText("Upload bank CSV")).toBeTruthy()
  })
  it("shows a debit order with a masked account", async () => {
    data["/debit-orders"] = [{ id: "d1", leaseId: "l", lessee: "Thandi", unit: "1A", holder: "T Mokoena", bank: "FNB", branch: "250655", accountMasked: "****1234", accountType: "CURRENT", collectionDay: 25, mandateSignedOn: "2026-11-01", status: "ACTIVE" }]
    wrap(<CollectionsTab part="debit" />)
    await waitFor(() => expect(screen.getByText(/\*\*\*\*1234/)).toBeTruthy())
    expect(screen.getByText("Download collection file")).toBeTruthy()
  })
  it("shows a pending screening with record result", async () => {
    data["/screenings"] = [{ id: "s1", leaseId: null, applicant: "Pieter", provider: "Bureau", score: null, reportRef: null, notes: null, status: "PENDING", createdOn: "2026-12-20", decidedOn: null }]
    wrap(<CollectionsTab part="screening" />)
    await waitFor(() => expect(screen.getByText("Pieter")).toBeTruthy())
    expect(screen.getByText("Record result")).toBeTruthy()
  })
})
