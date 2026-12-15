// src/pages/bookings/details.logic.ts
// Editing a booking's client details: which bookings can be edited, and the checks before saving.

export function canEditDetails(status: string): boolean {
  return status === "PENDING" || status === "CONFIRMED" || status === "IN_PROGRESS"
}

export interface DetailsForm { clientName: string; clientEmail: string; clientPhone: string; notes: string }

export function checkDetails(f: DetailsForm): string | null {
  if (!f.clientName.trim()) return "The client's name cannot be empty."
  if (f.clientName.trim().length > 200) return "The name is too long."
  const e = f.clientEmail.trim()
  if (e && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e)) return "That email address does not look right."
  if (f.clientPhone.trim().length > 30) return "The phone number is too long."
  if (f.notes.length > 2000) return "The notes are too long (2,000 characters at most)."
  return null
}

export function changed(a: DetailsForm, b: DetailsForm): boolean {
  return a.clientName.trim() !== b.clientName.trim() || a.clientEmail.trim() !== b.clientEmail.trim()
    || a.clientPhone.trim() !== b.clientPhone.trim() || a.notes.trim() !== b.notes.trim()
}

export function toForm(b: { clientName?: string | null; clientEmail?: string | null; clientPhone?: string | null; notes?: string | null }): DetailsForm {
  return { clientName: b.clientName ?? "", clientEmail: b.clientEmail ?? "", clientPhone: b.clientPhone ?? "", notes: b.notes ?? "" }
}
