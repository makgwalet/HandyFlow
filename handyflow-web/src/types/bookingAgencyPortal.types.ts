// src/types/bookingAgencyPortal.types.ts
// Mirrors the portal DTOs: PortalClientSummaryResponse, BookAgencyInvoiceResponse, BookingResponse and ActivityRules.Summary.

export interface PortalClientSummary {
  clientId: string
  tradingName: string
  /** Bookings waiting for this client to approve or decline. */
  pendingApprovals?: number
}

export interface PortalCreditNote {
  id: string
  invoiceId: string
  invoiceNumber: string
  creditNumber: string
  issueDate: string
  reason: string
  total: number
}

export interface PortalInvoice {
  id: string
  invoiceNumber: string
  description: string | null
  periodStart: string
  periodEnd: string
  invoiceDate: string
  dueDate: string
  subtotal: number
  vatAmount: number
  total: number
  amountPaid: number
  balance: number
  status: string
  voidReason?: string | null
}

export interface PortalBooking {
  id: string
  bookingNumber: string
  resourceName: string
  offeringName: string
  customerName: string
  customerPhone: string | null
  customerEmail: string | null
  startDatetime: string
  endDatetime: string
  status: string
  notes: string | null
  cancelReason: string | null
  /** CANCEL or RESCHEDULE while the client's request is waiting for the agency. */
  changeRequestType?: "CANCEL" | "RESCHEDULE" | null
}

export interface PortalActivity {
  total: number
  confirmed: number
  completed: number
  cancelled: number
  noShow: number
  noShowRatePercent: number
  byService: { name: string; count: number }[]
  byStaff: { name: string; count: number }[]
  /** Monday first. */
  byWeekday: number[]
  busiestHour: number | null
}

/** A message the agency took for this client (same shape the staff see). */
export interface PortalMessage {
  id: string
  callerName: string
  callerPhone: string | null
  callerEmail: string | null
  body: string
  urgency: "NORMAL" | "URGENT"
  status: "NEW" | "READ" | "CLOSED"
  takenAt: string
  readAt: string | null
}
