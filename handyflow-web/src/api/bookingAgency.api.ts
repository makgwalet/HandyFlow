// src/api/bookingAgency.api.ts — staff-facing API client
// Same caveat as every *.api.ts addition this session: written against
// the confirmed backend contract, not against a verified real
// apiClient/axios setup — check actual call syntax against your other
// staff api files before assuming this compiles byte-for-byte.
import { apiClient } from "./client"
import { saveBlob } from "./recipientAccess.client"
import type {
  BookAgencyClient, BookAgencyResource, BookAgencyOffering, BookAgencyBooking, PortalAccessGrant,
  WeeklyHours, DayHours, Closure, Availability, ClientStatement, AgencyPrivacy, AccessLogEntry,
} from "../types/bookingAgency.types"
import type { BookAgencyInvoice, CreditNote, ExtraInvoiceLine, InvoiceLine, InvoicePreview } from "../types/bookingAgency.types";

interface PageResponse<T> { content: T[]; totalElements: number; totalPages: number; number: number }

export const bookingAgencyApi = {
  // Profile
  getProfile: () => apiClient.get("/api/v1/booking-agency/profile").then(r => r.data),
  upsertProfile: (body: any) => apiClient.put("/api/v1/booking-agency/profile", body).then(r => r.data),

  // Clients
  getClients: (page = 0, size = 50) =>
    apiClient.get(`/api/v1/booking-agency/clients?page=${page}&size=${size}`).then(r => r.data as PageResponse<BookAgencyClient>),
  createClient: (body: Partial<BookAgencyClient>) =>
    apiClient.post("/api/v1/booking-agency/clients", body).then(r => r.data as BookAgencyClient),
   updateClient: (id: string, body: Partial<BookAgencyClient> & { clearBlankBilling?: boolean }) =>
    apiClient.put(`/api/v1/booking-agency/clients/${id}`, body).then(r => r.data as BookAgencyClient),
  deactivateClient: (id: string) => apiClient.post(`/api/v1/booking-agency/clients/${id}/deactivate`).then(r => r.data),
  reactivateClient: (id: string) => apiClient.post(`/api/v1/booking-agency/clients/${id}/reactivate`).then(r => r.data),

  // Resources
  getResources: (clientId: string) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/resources`).then(r => r.data as BookAgencyResource[]),
   createResource: (body: Partial<BookAgencyResource>) =>
    apiClient.post("/api/v1/booking-agency/resources", body).then(r => r.data as BookAgencyResource),
  updateResource: (id: string, body: Partial<BookAgencyResource>) =>
    apiClient.put(`/api/v1/booking-agency/resources/${id}`, body).then(r => r.data as BookAgencyResource),
  deactivateResource: (id: string) => apiClient.post(`/api/v1/booking-agency/resources/${id}/deactivate`).then(r => r.data),
  reactivateResource: (id: string) => apiClient.post(`/api/v1/booking-agency/resources/${id}/reactivate`).then(r => r.data),

  // Offerings
  getOfferings: (clientId: string) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/offerings`).then(r => r.data as BookAgencyOffering[]),
  createOffering: (body: Partial<BookAgencyOffering>) =>
    apiClient.post("/api/v1/booking-agency/offerings", body).then(r => r.data as BookAgencyOffering),
  updateOffering: (id: string, body: Partial<BookAgencyOffering>) =>
    apiClient.put(`/api/v1/booking-agency/offerings/${id}`, body).then(r => r.data as BookAgencyOffering),
  deactivateOffering: (id: string) => apiClient.post(`/api/v1/booking-agency/offerings/${id}/deactivate`).then(r => r.data),

  // Bookings
  getBookings: (clientId: string, page = 0) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/bookings?page=${page}`).then(r => r.data as PageResponse<BookAgencyBooking>),
  createBooking: (clientId: string, body: Partial<BookAgencyBooking> & { resourceId: string; offeringId: string; startDatetime: string }) =>
    apiClient.post(`/api/v1/booking-agency/clients/${clientId}/bookings`, body).then(r => r.data as BookAgencyBooking),
  cancelBooking: (id: string, reason?: string) => apiClient.post(`/api/v1/booking-agency/bookings/${id}/cancel`, { reason: reason ?? null }).then(r => r.data as BookAgencyBooking),
  /** Leaves the booking as it is and clears the client's request to change it. */
  dismissChangeRequest: (id: string) => apiClient.post(`/api/v1/booking-agency/bookings/${id}/dismiss-request`).then(r => r.data as BookAgencyBooking),
  /** Confirms a waiting booking on the client's behalf. */
  confirmBooking: (id: string) => apiClient.post(`/api/v1/booking-agency/bookings/${id}/confirm`).then(r => r.data as BookAgencyBooking),
  rescheduleBooking: (id: string, startDatetime: string, resourceId?: string) =>
    apiClient.post(`/api/v1/booking-agency/bookings/${id}/reschedule`, { startDatetime, resourceId: resourceId ?? null }).then(r => r.data as BookAgencyBooking),

  // Diary: weekly hours, closures, availability
  getDiary: (clientId: string, from: string, to: string) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/diary?from=${from}&to=${to}`).then(r => r.data as BookAgencyBooking[]),
  /** One day across every client (default today), earliest first. */
  getDay: (date?: string) =>
    apiClient.get(`/api/v1/booking-agency/day${date ? `?date=${date}` : ""}`).then(r => r.data as { clientId: string; clientName: string; clientTimezone: string; booking: BookAgencyBooking }[]),
  getWeeklyHours: (resourceId: string) => apiClient.get(`/api/v1/booking-agency/resources/${resourceId}/hours`).then(r => r.data as WeeklyHours),
  setWeeklyHours: (resourceId: string, days: DayHours[]) => apiClient.put(`/api/v1/booking-agency/resources/${resourceId}/hours`, { days }).then(r => r.data as WeeklyHours),
  getClosures: (clientId: string, from?: string) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/closures${from ? `?from=${from}` : ""}`).then(r => r.data as Closure[]),
  addClosure: (clientId: string, body: { resourceId?: string | null; dateFrom: string; dateTo: string; reason?: string }) =>
    apiClient.post(`/api/v1/booking-agency/clients/${clientId}/closures`, body).then(r => r.data as Closure),
  deleteClosure: (clientId: string, closureId: string) => apiClient.delete(`/api/v1/booking-agency/clients/${clientId}/closures/${closureId}`).then(r => r.data),
  getAvailability: (clientId: string, offeringId: string, date: string, resourceId?: string, ignoreBookingId?: string) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/availability?offeringId=${offeringId}&date=${date}${resourceId ? `&resourceId=${resourceId}` : ""}${ignoreBookingId ? `&ignoreBookingId=${ignoreBookingId}` : ""}`).then(r => r.data as Availability),
  completeBooking: (id: string) => apiClient.post(`/api/v1/booking-agency/bookings/${id}/complete`).then(r => r.data as BookAgencyBooking),
  markNoShow: (id: string) => apiClient.post(`/api/v1/booking-agency/bookings/${id}/no-show`).then(r => r.data as BookAgencyBooking),

  // Portal invites
  getPortalAccessGrants: (clientId: string) =>
    apiClient.get(`/api/v1/booking-agency/clients/${clientId}/portal-invites`).then(r => r.data as PortalAccessGrant[]),
  invitePortalUser: (clientId: string, email: string) =>
    apiClient.post(`/api/v1/booking-agency/clients/${clientId}/portal-invites`, { email }).then(r => r.data as PortalAccessGrant),
   revokePortalAccess: (clientId: string, grantId: string) =>
    apiClient.post(`/api/v1/booking-agency/clients/${clientId}/portal-invites/${grantId}/revoke`).then(r => r.data as PortalAccessGrant),


 generateInvoice: (clientId: string, body: { periodStart: string; periodEnd: string; invoiceDate: string; dueDate: string; includeVat: boolean; extraLines?: ExtraInvoiceLine[] }) =>
      apiClient.post(`/api/v1/booking-agency/clients/${clientId}/invoices`, body).then(r => r.data as BookAgencyInvoice),
  previewInvoice: (clientId: string, periodStart: string, periodEnd: string) =>
      apiClient.get(`/api/v1/booking-agency/clients/${clientId}/invoice-preview?periodStart=${periodStart}&periodEnd=${periodEnd}`).then(r => r.data as InvoicePreview),
  getInvoiceLines: (id: string) =>
      apiClient.get(`/api/v1/booking-agency/invoices/${id}/lines`).then(r => r.data as InvoiceLine[]),
     getInvoices: (clientId: string, page = 0) =>
      apiClient.get(`/api/v1/booking-agency/clients/${clientId}/invoices?page=${page}`).then(r => r.data as PageResponse<BookAgencyInvoice>),
 sendInvoice: (id: string) => apiClient.post(`/api/v1/booking-agency/invoices/${id}/send`).then(r => r.data as BookAgencyInvoice),
  recordPayment: (id: string, body: { amount: number; paidDate: string; method?: string; reference?: string; bankAccountId?: string }) =>
      apiClient.post(`/api/v1/booking-agency/invoices/${id}/payments`, body).then(r => r.data as BookAgencyInvoice),
  voidInvoice: (id: string, reason?: string) =>
      apiClient.post(`/api/v1/booking-agency/invoices/${id}/void`, { reason: reason ?? null }).then(r => r.data as BookAgencyInvoice),
  getStatement: (clientId: string, asOf?: string) =>
      apiClient.get(`/api/v1/booking-agency/clients/${clientId}/statement${asOf ? `?asOf=${asOf}` : ""}`).then(r => r.data as ClientStatement),
  downloadInvoicePdf: async (id: string, number: string) => {
    const r = await apiClient.get(`/api/v1/booking-agency/invoices/${id}/pdf`, { responseType: "blob" })
    saveBlob(r.data as Blob, `Invoice ${number}.pdf`)
  },
  getCreditNotes: (invoiceId: string) =>
    apiClient.get(`/api/v1/booking-agency/invoices/${invoiceId}/credit-notes`).then(r => r.data as CreditNote[]),
  createCreditNote: (invoiceId: string, body: { amount: number; reason: string }) =>
    apiClient.post(`/api/v1/booking-agency/invoices/${invoiceId}/credit-notes`, body).then(r => r.data as CreditNote),
  downloadCreditNotePdf: async (id: string, number: string) => {
    const r = await apiClient.get(`/api/v1/booking-agency/credit-notes/${id}/pdf`, { responseType: "blob" })
    saveBlob(r.data as Blob, `Credit note ${number}.pdf`)
  },
  emailCreditNote: (id: string) => apiClient.post(`/api/v1/booking-agency/credit-notes/${id}/email`).then(r => r.data as string),
  emailStatement: (clientId: string) =>
    apiClient.post(`/api/v1/booking-agency/clients/${clientId}/statement/email`).then(r => r.data as string),
  downloadStatementPdf: async (clientId: string, clientName: string) => {
    const r = await apiClient.get(`/api/v1/booking-agency/clients/${clientId}/statement/pdf`, { responseType: "blob" })
    saveBlob(r.data as Blob, `Statement ${clientName.replace(/[^A-Za-z0-9 ._-]/g, "")}.pdf`)
  },
  getPrivacy: (clientId: string) => apiClient.get(`/api/v1/booking-agency/clients/${clientId}/privacy`).then(r => r.data as AgencyPrivacy),
  saveAgreement: (clientId: string, signedOn: string | null, reference?: string) =>
      apiClient.put(`/api/v1/booking-agency/clients/${clientId}/privacy/agreement`, { signedOn, reference: reference ?? null }).then(r => r.data as AgencyPrivacy),
  getAccessLog: (clientId: string, offset = 0) =>
      apiClient.get(`/api/v1/booking-agency/clients/${clientId}/privacy/access-log?limit=50&offset=${offset}`).then(r => r.data as AccessLogEntry[]),
  downloadCustomerData: async (clientId: string, clientName: string) => {
    const r = await apiClient.get(`/api/v1/booking-agency/clients/${clientId}/privacy/export`, { responseType: "blob" })
    saveBlob(r.data as Blob, `Customer data ${clientName.replace(/[^A-Za-z0-9 ._-]/g, "")}.json`)
  },
  removeCustomerData: (clientId: string, clientName: string) =>
      apiClient.post(`/api/v1/booking-agency/clients/${clientId}/privacy/remove-customer-data`, { clientName }).then(r => r.data as { bookingsCleared: number }),
}
