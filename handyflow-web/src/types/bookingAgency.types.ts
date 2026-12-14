// src/types/bookingAgency.types.ts — staff-facing types

export interface BookAgencyClient {
  id: string
  tradingName: string
  businessType: string | null
  timezone: string
  contactName: string | null
  contactEmail: string | null
  contactPhone: string | null
  onboardedAt: string
  status: "ACTIVE" | "INACTIVE"
  notes: string | null
  createdAt: string
  monthlyRetainerAmount: number | null
  includedBookings?: number | null
  extraBookingFee?: number | null
  /** False: this client's customers get no booking reminders. Missing means on. */
  customerReminders?: boolean
  /** True: new bookings wait (PENDING) until the client approves them in the portal. Missing means no. */
  requiresApproval?: boolean
}

export interface BookAgencyResource {
  id: string
  clientId: string
  name: string
  roleDescription: string | null
  workingHoursStart: string | null // "HH:mm:ss"
  workingHoursEnd: string | null
  active: boolean
}

export interface BookAgencyOffering {
  id: string
  clientId: string
  name: string
  durationMinutes: number
  bufferMinutes: number
  price: number | null
  active: boolean
}

export interface BookAgencyBooking {
  id: string
  bookingNumber: string
  clientId: string
  resourceId: string
  resourceName: string
  offeringId: string
  offeringName: string
  customerName: string
  customerPhone: string | null
  customerEmail: string | null
  startDatetime: string
  endDatetime: string
  status: "PENDING" | "CONFIRMED" | "CANCELLED" | "COMPLETED" | "NO_SHOW"
  notes: string | null
  createdAt: string
  bufferMinutes?: number
  cancelReason?: string | null
  createdBy?: string | null
  rescheduledCount?: number
  /** The client has asked the agency to cancel or move this booking. */
  changeRequestType?: "CANCEL" | "RESCHEDULE" | null
  changeRequestNote?: string | null
  changeRequestedAt?: string | null
}

export interface PortalAccessGrant {
  id: string
  inviteEmail: string
  status: "PENDING" | "ACTIVE" | "REVOKED"
  invitedAt: string
  acceptedAt: string | null
  revokedAt: string | null
}

export interface BookAgencyInvoice {
      id: string
      invoiceNumber: string
      description: string
      periodStart: string
      periodEnd: string
      invoiceDate: string
      dueDate: string
      subtotal: number
      vatAmount: number
      total: number
      amountPaid: number
      amountCredited?: number
      balance: number
      status: "DRAFT" | "SENT" | "PARTIAL" | "PAID" | "OVERDUE" | "VOID" | "CREDITED"
      sentAt: string | null
      paidAt: string | null
      voidReason?: string | null
    }
export interface DayHours { weekday: number; openTime: string; closeTime: string; breakStart: string | null; breakEnd: string | null }
export interface WeeklyHours { resourceId: string; custom: boolean; days: DayHours[] }
export interface Closure { id: string; clientId: string; resourceId: string | null; resourceName: string | null; dateFrom: string; dateTo: string; reason: string | null }
export interface FreeSlots { resourceId: string; resourceName: string; starts: string[] }
export interface Availability { clientId: string; offeringId: string; date: string; durationMinutes: number; bufferMinutes: number; resources: FreeSlots[] }

export interface StatementLine { invoiceId: string; invoiceNumber: string; invoiceDate: string; dueDate: string; total: number; amountPaid: number; balance: number; daysOverdue: number; bucket: "CURRENT" | "D1_30" | "D31_60" | "D61_90" | "D90_PLUS" }
export interface ClientStatement { clientId: string; clientName: string; asOf: string; lines: StatementLine[]; buckets: Record<string, number>; totalOutstanding: number }

export interface AgencyPrivacy { operatorAgreementOn: string | null; operatorAgreementRef: string | null; lastExportAt: string | null; customerDataRemovedAt: string | null; bookings: number; customers: number }
export interface AccessLogEntry { id: string; bookingId: string | null; userId: string | null; userName: string | null; action: string; detail: string | null; at: string }

export interface InvoiceLine { description: string; unit: string; quantity: number; unitPrice: number; amount: number }

/** What an invoice for a period would contain. `problem` is null when it can be made. */
export interface InvoicePreview {
  billableBookings: number; includedBookings: number | null; extraBookings: number
  lines: InvoiceLine[]; subtotal: number; problem: string | null
}

export interface ExtraInvoiceLine { description: string; quantity: number; unitPrice: number }

export interface CreditNote {
  id: string; invoiceId: string; creditNumber: string; issueDate: string; reason: string
  subtotal: number; vatAmount: number; total: number; createdByName: string | null; createdAt: string
}
