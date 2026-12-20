// Screen sweep: every new Property section renders with an empty server and with a small realistic one, without throwing.
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, waitFor, cleanup } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const data: Record<string, unknown> = {}
vi.mock("../../api/client", () => ({
  apiClient: {
    get: vi.fn(async (url: string) => {
      const key = Object.keys(data).find(k => url.includes(k))
      return { data: { data: key ? data[key] : [] } }
    }),
    post: vi.fn(async () => ({ data: { data: {} } })), put: vi.fn(async () => ({ data: { data: {} } })), delete: vi.fn(async () => ({ data: {} })),
  },
}))
vi.mock("../../api/bankAccounts", () => ({ fetchBankAccounts: async () => [] }))
vi.mock("../../hooks/usePermission", () => ({ usePermission: () => true }))
vi.mock("../agriculture/agDownload", () => ({ downloadFile: vi.fn() }))

import BillingTab from "./BillingTab"
import LedgerTab from "./LedgerTab"
import ArrearsTab from "./ArrearsTab"
import DepositsTab from "./DepositsTab"
import NoticesTab from "./NoticesTab"
import PropertySettingsTab from "./PropertySettingsTab"

const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)

afterEach(cleanup)
beforeEach(() => { for (const k of Object.keys(data)) delete data[k] })

describe("property money screens", () => {
  it("render empty", async () => {
    for (const ui of [<BillingTab />, <LedgerTab />, <ArrearsTab onOpenLease={() => {}} />, <DepositsTab />, <NoticesTab />]) {
      const { unmount } = wrap(ui); await new Promise(r => setTimeout(r, 20)); unmount()
    }
  })

  it("billing shows the preview and the post button", async () => {
    data["billing/preview"] = { year: 2026, month: 12, newCharges: 1, skipped: 0, totalExcl: 1000, totalVat: 0, totalGross: 1000,
      lines: [{ leaseId: "l1", lessee: "Thandi", unit: "1A", chargeType: "RENT", description: "Rent December", excl: 1000, vat: 0, gross: 1000, dueDate: "2026-12-01", status: "NEW", note: null }] }
    wrap(<BillingTab />)
    await waitFor(() => expect(screen.getByText("Thandi")).toBeTruthy())
    expect(screen.getByText("Post 1 charge(s)")).toBeTruthy()
  })

  it("arrears lists who is overdue", async () => {
    data["/arrears"] = [{ leaseId: "l1", lessee: "Thandi", unit: "1A", email: null, overdue: 2150, current: 0, oldestDaysOverdue: 40, bucket: "D31_60" }]
    wrap(<ArrearsTab onOpenLease={() => {}} />)
    await waitFor(() => expect(screen.getByText("Thandi")).toBeTruthy())
    expect(screen.getByText("No email address")).toBeTruthy()
  })

  it("deposit register shows an overdue refund", async () => {
    data["/deposits"] = [{ leaseId: "l1", lessee: "Thandi", unit: "1A", required: 8500, held: 8500, interest: 36.1, status: "HELD", leaseEnd: "2026-11-30", refundDeadline: "2026-12-21", refundOverdue: true }]
    wrap(<DepositsTab />)
    await waitFor(() => expect(screen.getByText(/overdue\)/)).toBeTruthy())
  })

  it("settings load", async () => {
    data["/settings"] = { graceDays: 3, arAccountCode: "1100", rentAccountCode: "4000", otherIncomeCode: "4000", vatAccountCode: "2100", depositAccountCode: "2500", depositInterestCode: "5900", autoBilling: false }
    data["comms/settings"] = { remindersEnabled: false, reminderSteps: "3,10,21", digestEnabled: true, notifyEmail: null, replyToEmail: null }
    wrap(<PropertySettingsTab />)
    await waitFor(() => expect(screen.getByText("Save settings")).toBeTruthy())
  })
})
