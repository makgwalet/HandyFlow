// src/pages/hr/payslipDelivery.logic.ts
//
// E-mailing a finalised run's payslips, and the pack of them. Off until switched on. The server does the work and keeps the log.
export const payslipDeliveryStatusUrl = (runId: string) => `/api/v1/hr/pay-runs/${runId}/payslip-delivery`
export const payslipDeliverySendUrl = (runId: string, resend: boolean) => `/api/v1/hr/pay-runs/${runId}/payslip-delivery/send?resend=${resend}`
export const payslipPackUrl = (runId: string) => `/api/v1/hr/pay-runs/${runId}/payslip-pack`
export const payslipPackFile = (runNumber: string) => `Payslips ${runNumber.replace(/[^A-Za-z0-9 ._-]/g, "_")}.zip`

export const DELIVERY_NOTE =
  "Payslips are sent as PDF attachments to the e-mail address on each employee's record. The PDF is not password-protected, and an e-mail can be read by anyone with access to the mailbox, " +
  "so switch this on only if your staff agree to receive payslips this way. Every attempt is kept in a log. The pack holds everyone's pay: keep it safe."

export interface DeliveryLine { payslipId: string; employeeName: string; maskedEmail: string; status: "SENT" | "FAILED" | "NOT_SENT"; detail: string | null; at: string | null }
export interface DeliveryStatus { payRunId: string; payRunNumber: string; emailEnabled: boolean; sent: number; failed: number; notSent: number; lines: DeliveryLine[] }
export interface DeliveryResult { sent: number; failed: number; skipped: number; remaining: number; notes: string[] }

export const canDeliverPayslips = (permissions: string[]) => permissions.includes("PAYROLL_STATUTORY_EXPORT")
export const canSetDelivery = (permissions: string[]) => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")
export const deliveryReasonProblem = (reason: string) => reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null
export const STATUS_LABEL: Record<string, string> = { SENT: "Sent", FAILED: "Could not be sent", NOT_SENT: "Not sent yet" }
