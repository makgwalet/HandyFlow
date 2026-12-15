// src/api/bookingAgencyPortal.api.ts
// The client portal's calls. apiClient already unwraps {success, message, data} to just data.
import { bookingAgencyPortalApiClient as apiClient } from "./bookingAgencyPortal.client"
import { saveBlob } from "./recipientAccess.client"
import type { InteractionSummary, Rulebook, RulebookOverview } from "../types/bookingAgency.types"
import type { PortalActivity, PortalBooking, PortalClientSummary, PortalCreditNote, PortalInvoice, PortalMessage } from "../types/bookingAgencyPortal.types"

const base = "/api/v1/booking-agency/portal"

export const bookingAgencyPortalApi = {
  login: (body: { email: string; password: string }) =>
    apiClient.post(`${base}/auth/login`, body).then(r => r.data as {
      token: string; portalUserId: string; email: string; fullName: string
    }),
  register: (body: { inviteToken: string; password: string; fullName: string }) =>
    apiClient.post(`${base}/auth/register`, body).then(r => r.data as {
      token: string; portalUserId: string; email: string; fullName: string
    }),
  getMyClients: () => apiClient.get(`${base}/clients`).then(r => r.data as PortalClientSummary[]),
  /** The server sends a plain list (it used to be read as a page, which showed nothing). */
  getMyInvoices: (clientId: string) => apiClient.get(`${base}/clients/${clientId}/invoices`).then(r => r.data as PortalInvoice[]),
  getMyDiary: (clientId: string, from: string, to: string) =>
    apiClient.get(`${base}/clients/${clientId}/diary?from=${from}&to=${to}`).then(r => r.data as PortalBooking[]),
  getMyInteractionSummary: (clientId: string, month: string) =>
    apiClient.get(`${base}/clients/${clientId}/interactions/summary?month=${month}`).then(r => r.data as InteractionSummary),
  getMyRulebook: (clientId: string) => apiClient.get(`${base}/clients/${clientId}/rulebook`).then(r => r.data as RulebookOverview),
  approveRulebook: (clientId: string, versionId: string) =>
    apiClient.post(`${base}/clients/${clientId}/rulebook/${versionId}/approve`).then(r => r.data as Rulebook),
  askRulebookChanges: (clientId: string, versionId: string, note: string) =>
    apiClient.post(`${base}/clients/${clientId}/rulebook/${versionId}/changes`, { note }).then(r => r.data as Rulebook),
  getMyMessages: (clientId: string) => apiClient.get(`${base}/clients/${clientId}/messages`).then(r => r.data as PortalMessage[]),
  getMyUnreadMessages: (clientId: string) => apiClient.get(`${base}/clients/${clientId}/messages/unread-count`).then(r => r.data as number),
  markMessageRead: (clientId: string, messageId: string) =>
    apiClient.post(`${base}/clients/${clientId}/messages/${messageId}/read`).then(r => r.data as PortalMessage),
  getMyWaiting: (clientId: string) => apiClient.get(`${base}/clients/${clientId}/waiting`).then(r => r.data as PortalBooking[]),
  requestChange: (clientId: string, bookingId: string, type: "CANCEL" | "RESCHEDULE", note?: string) =>
    apiClient.post(`${base}/clients/${clientId}/bookings/${bookingId}/request-change`, { type, note: note?.trim() || null }).then(r => r.data as PortalBooking),
  approveBooking: (clientId: string, bookingId: string) =>
    apiClient.post(`${base}/clients/${clientId}/bookings/${bookingId}/approve`).then(r => r.data as PortalBooking),
  declineBooking: (clientId: string, bookingId: string, reason?: string) =>
    apiClient.post(`${base}/clients/${clientId}/bookings/${bookingId}/decline`, { reason: reason?.trim() || null }).then(r => r.data as PortalBooking),
  getMyActivity: (clientId: string, month: string) =>
    apiClient.get(`${base}/clients/${clientId}/activity?month=${month}`).then(r => r.data as PortalActivity),
  downloadInvoice: async (invoiceId: string, number: string) => {
    const r = await apiClient.get(`${base}/invoices/${invoiceId}/pdf`, { responseType: "blob" })
    saveBlob(r.data as Blob, `Invoice ${number}.pdf`)
  },
  getMyCreditNotes: (clientId: string) => apiClient.get(`${base}/clients/${clientId}/credit-notes`).then(r => r.data as PortalCreditNote[]),
  downloadCreditNote: async (id: string, number: string) => {
    const r = await apiClient.get(`${base}/credit-notes/${id}/pdf`, { responseType: "blob" })
    saveBlob(r.data as Blob, `Credit note ${number}.pdf`)
  },
  downloadStatement: async (clientId: string) => {
    const r = await apiClient.get(`${base}/clients/${clientId}/statement/pdf`, { responseType: "blob" })
    saveBlob(r.data as Blob, "Statement.pdf")
  },
}
