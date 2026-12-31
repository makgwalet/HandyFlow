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
  /** The line customers dial; the agency answers it for this client. */
  answeringNumber?: string | null
  /** Contacts handled (from the interaction log) that the retainer covers each month. */
  includedInteractions?: number | null
  interactionFee?: number | null
  minuteFee?: number | null
  /** False: this client's customers get no booking reminders. Missing means on. */
  customerReminders?: boolean
  /** False: no move/cancel link in this client's customer emails. Missing means on. */
  customerSelfService?: boolean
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
  /** Worked out by the server: WAITING, EXPIRED, ACTIVE or REMOVED. Older servers leave these out. */
  state?: "WAITING" | "EXPIRED" | "ACTIVE" | "REMOVED"
  inviteExpiresAt?: string | null
  canResend?: boolean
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
      vatType?: string | null
      vatRate?: number | null
      total: number
      amountPaid: number
      amountCredited?: number
      /** What a credit note can still be made for (total less credit notes made). */
      creditable?: number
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
  billableContacts?: number; extraContacts?: number; handledMinutes?: number
}

export interface ExtraInvoiceLine { description: string; quantity: number; unitPrice: number }

export interface CreditNote {
  id: string; invoiceId: string; creditNumber: string; issueDate: string; reason: string
  subtotal: number; vatAmount: number; total: number; createdByName: string | null; createdAt: string
}

/** A message the agency took for a client. */
export interface AgencyMessage {
  id: string
  clientId: string
  callerName: string
  callerPhone: string | null
  callerEmail: string | null
  body: string
  urgency: "NORMAL" | "URGENT"
  status: "NEW" | "READ" | "CLOSED"
  takenByName: string | null
  takenAt: string
  emailedAt: string | null
  readAt: string | null
  readBy: string | null
  nudgeCount: number
  closedAt: string | null
  closedByName: string | null
}

export type InteractionChannel = "CALL" | "CHAT" | "EMAIL" | "WHATSAPP" | "SMS" | "OTHER"
export type InteractionOutcome = "BOOKED" | "RESCHEDULED" | "CANCELLED" | "MESSAGE_TAKEN" | "INFO_GIVEN" | "TRANSFERRED" | "SPAM" | "OTHER"

/** One contact the agency handled for a client. The log cannot be edited afterwards. */
export interface AgencyInteraction {
  id: string
  clientId: string
  channel: InteractionChannel
  direction: "IN" | "OUT"
  outcome: InteractionOutcome
  callerName: string | null
  callerPhone: string | null
  startedAt: string
  durationSeconds: number
  notes: string | null
  agentName: string | null
  loggedAt: string
}

/** What was handled for one client in one month. */
export interface InteractionSummary {
  month: string
  total: number
  totalMinutes: number
  byOutcome: Record<string, number>
  byChannel: Record<string, number>
}

/** How the agency answers and handles bookings for one client. */
export interface RulebookFaq { question: string; answer: string }
export interface RulebookContact { name: string; role: string; phone: string; email: string; when: string }
export type RulebookStatus = "DRAFT" | "SENT" | "CHANGES_ASKED" | "APPROVED" | "SUPERSEDED"
export interface Rulebook {
  id: string
  clientId: string
  version: number
  status: RulebookStatus
  greeting: string
  closing: string
  bookingRules: string
  faqs: RulebookFaq[]
  contacts: RulebookContact[]
  createdByName: string | null
  createdAt: string
  updatedByName: string | null
  updatedAt: string
  sentAt: string | null
  sentByName: string | null
  decidedAt: string | null
  decidedBy: string | null
  decidedVia: "PORTAL" | "STAFF" | null
  decisionNote: string | null
  /** Only set by "send to client": false means the client has no contact email. */
  emailed?: boolean | null
}
export interface RulebookSummary { id: string; version: number; status: RulebookStatus; updatedAt: string; decidedAt: string | null; decidedBy: string | null; decidedVia: "PORTAL" | "STAFF" | null }
export interface RulebookOverview { approved: Rulebook | null; open: Rulebook | null; history: RulebookSummary[] }
export interface RulebookSave { greeting: string; closing: string; bookingRules: string; faqs: RulebookFaq[]; contacts: RulebookContact[] }

/** A client found for an agent, by dialled number or name. */
export interface ClientLookup { id: string; tradingName: string; businessType: string | null; contactName: string | null; contactPhone: string | null; answeringNumber: string | null; status: "ACTIVE" | "INACTIVE"; matchedOn: string }

// Reminder log (BA-23)
export interface ReminderSent { kind: "BOOKING" | "APPROVAL" | "INVOICE"; at: string; clientId: string; clientName: string; reference: string; who: string | null; detail: string }
export interface ReminderUpcoming {
  clientId: string; clientName: string; bookingNumber: string; customerName: string; customerEmail: string | null; offering: string | null
  start: string; state: "SENT" | "OFF" | "NO_EMAIL" | "TOO_CLOSE" | "WAITING" | "DUE_NOW"; reason: string; goesOutFrom: string | null; willSend: boolean
}
export interface ReminderLog { days: number; sent: ReminderSent[]; upcoming: ReminderUpcoming[] }
