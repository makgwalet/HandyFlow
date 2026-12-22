import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import PayslipDeliveryPanel from "./PayslipDeliveryPanel"
import PayslipDeliverySettingsPanel from "./PayslipDeliverySettingsPanel"
import { canDeliverPayslips, canSetDelivery, deliveryReasonProblem, payslipDeliverySendUrl, payslipDeliveryStatusUrl, payslipPackFile, payslipPackUrl, type DeliveryStatus } from "./payslipDelivery.logic"
import { apiClient } from "../../api/client"

vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), put: vi.fn(), post: vi.fn() } }))

const status = (on: boolean, sent = 0): DeliveryStatus => ({ payRunId: "r1", payRunNumber: "PR-1", emailEnabled: on, sent, failed: 1, notSent: 1,
  lines: [{ payslipId: "p1", employeeName: "Thandi Zulu", maskedEmail: "t***@example.co.za", status: sent ? "SENT" : "NOT_SENT", detail: null, at: null },
          { payslipId: "p2", employeeName: "Sipho Nkosi", maskedEmail: "", status: "FAILED", detail: "The e-mail could not be sent (X).", at: null }] })
const wrap = (ui: any) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
const exp = ["PAYROLL_STATUTORY_EXPORT"]

afterEach(() => cleanup())
beforeEach(() => { vi.mocked(apiClient.get).mockReset(); vi.mocked(apiClient.put).mockReset(); vi.mocked(apiClient.post).mockReset() })

describe("payslip delivery logic", () => {
  it("builds urls and names", () => {
    expect(payslipDeliveryStatusUrl("r")).toBe("/api/v1/hr/pay-runs/r/payslip-delivery")
    expect(payslipDeliverySendUrl("r", true)).toBe("/api/v1/hr/pay-runs/r/payslip-delivery/send?resend=true")
    expect(payslipPackUrl("r")).toBe("/api/v1/hr/pay-runs/r/payslip-pack")
    expect(payslipPackFile("PR/../1")).toBe("Payslips PR_.._1.zip")
    expect(canDeliverPayslips(exp)).toBe(true); expect(canDeliverPayslips(["PAYROLL_READ"])).toBe(false)
    expect(canSetDelivery(["PAYROLL_CONFIGURATION_ADMIN"])).toBe(true); expect(canSetDelivery(exp)).toBe(false)
    expect(deliveryReasonProblem("no")).not.toBeNull(); expect(deliveryReasonProblem("staff agreed")).toBeNull()
  })
})

describe("PayslipDeliveryPanel", () => {
  it("shows nothing without the export right and asks for nothing until opened", () => {
    const { container } = wrap(<PayslipDeliveryPanel runId="r1" permissions={["PAYROLL_READ"]} />)
    expect(container.textContent).toBe("")
    cleanup(); wrap(<PayslipDeliveryPanel runId="r1" permissions={exp} />)
    expect(apiClient.get).not.toHaveBeenCalled()
  })
  it("says e-mailing is off and offers only the pack", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: status(false) } })
    wrap(<PayslipDeliveryPanel runId="r1" permissions={exp} />)
    fireEvent.click(screen.getByText("Show"))
    expect(await screen.findByText(/switched off/)).toBeTruthy()
    expect(screen.getByText("Download all payslips (ZIP)")).toBeTruthy()
    expect(screen.queryByText("E-mail payslips")).toBeNull()
  })
  it("sends, shows the result and the masked log", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: status(true) } })
    vi.mocked(apiClient.post).mockResolvedValue({ data: { data: { sent: 1, failed: 0, skipped: 1, remaining: 0, notes: ["1 payslips were skipped."] } } })
    wrap(<PayslipDeliveryPanel runId="r1" permissions={exp} />)
    fireEvent.click(screen.getByText("Show"))
    expect(await screen.findByLabelText("Delivery log")).toBeTruthy()
    expect(screen.getByText("t***@example.co.za")).toBeTruthy(); expect(screen.getByText("No valid address")).toBeTruthy()
    expect(screen.queryByText("E-mail everyone again")).toBeNull()
    fireEvent.click(screen.getByText("E-mail payslips"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/pay-runs/r1/payslip-delivery/send?resend=false"))
    expect(await screen.findByText(/1 sent, 0 failed, 1 skipped/)).toBeTruthy()
  })
  it("offers a resend only after something was sent, and explains a refusal", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: status(true, 1) } })
    vi.mocked(apiClient.post).mockRejectedValue({ response: { data: { message: "E-mailing payslips is switched off." } } })
    wrap(<PayslipDeliveryPanel runId="r1" permissions={exp} />)
    fireEvent.click(screen.getByText("Show"))
    fireEvent.click(await screen.findByText("E-mail everyone again"))
    await waitFor(() => expect(apiClient.post).toHaveBeenCalledWith("/api/v1/hr/pay-runs/r1/payslip-delivery/send?resend=true"))
    expect((await screen.findByRole("alert")).textContent).toContain("switched off")
  })
})

describe("PayslipDeliverySettingsPanel", () => {
  it("turns it on only with a reason, and sends nothing before that", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { emailEnabled: false } } }); vi.mocked(apiClient.put).mockResolvedValue({ data: {} })
    wrap(<PayslipDeliverySettingsPanel permissions={["PAYROLL_CONFIGURATION_ADMIN"]} />)
    expect(await screen.findByText(/E-mailing payslips: off/)).toBeTruthy()
    const b = screen.getByLabelText("Turn e-mailing payslips on") as HTMLButtonElement
    expect(b.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "staff asked" } })
    expect(b.disabled).toBe(false)
    fireEvent.click(b)
    await waitFor(() => expect(apiClient.put).toHaveBeenCalledWith("/api/v1/hr/payslip-delivery/settings", { emailEnabled: true, reason: "staff asked" }))
  })
  it("is read-only without the configure right", async () => {
    vi.mocked(apiClient.get).mockResolvedValue({ data: { data: { emailEnabled: true } } })
    wrap(<PayslipDeliverySettingsPanel permissions={exp} />)
    expect(await screen.findByText(/Only someone who configures payroll/)).toBeTruthy()
    expect(screen.queryByLabelText("Turn e-mailing payslips off")).toBeNull()
  })
})
