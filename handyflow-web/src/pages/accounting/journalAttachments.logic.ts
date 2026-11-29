/** Checks for supporting documents on a journal, mirroring the server's limits so a bad file is caught before it is sent. */
export const MAX_BYTES = 5 * 1024 * 1024
export const MAX_PER_JOURNAL = 10
export const ACCEPT = ".pdf,.png,.jpg,.jpeg,.csv,.xlsx"
const TYPES = [
  "application/pdf", "image/png", "image/jpeg", "text/csv",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
]
const EXTENSIONS = [".pdf", ".png", ".jpg", ".jpeg", ".csv", ".xlsx"]

export interface Attachment { id: string; fileName: string; contentType: string; sizeBytes: number; uploadedAt: string }

/** Why a file cannot be attached, or null. Browsers sometimes report no type for .csv, so the extension counts too. */
export function fileProblem(file: { name: string; type: string; size: number }, alreadyAttached: number): string | null {
  if (alreadyAttached >= MAX_PER_JOURNAL) return `A journal can have at most ${MAX_PER_JOURNAL} attachments.`
  if (file.size <= 0) return "The file is empty."
  if (file.size > MAX_BYTES) return "The file is larger than 5 MB."
  const okType = TYPES.includes(file.type.toLowerCase())
  const okName = EXTENSIONS.some(e => file.name.toLowerCase().endsWith(e))
  if (!okType && !okName) return "Attach a PDF, PNG, JPEG, CSV or Excel (.xlsx) file."
  return null
}

/** The type to send for a file whose browser type is blank (a .csv on some systems). */
export function typeFor(file: { name: string; type: string }): string {
  if (file.type) return file.type
  const n = file.name.toLowerCase()
  if (n.endsWith(".csv")) return "text/csv"
  if (n.endsWith(".pdf")) return "application/pdf"
  if (n.endsWith(".png")) return "image/png"
  if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg"
  if (n.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
  return file.type
}

export function sizeText(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

/** Only a draft journal's documents can be removed; on a posted one they are part of the record. */
export function canRemove(status: string, canManage: boolean): boolean {
  return canManage && status === "DRAFT"
}

export function asList(data: unknown): Attachment[] {
  return Array.isArray(data) ? (data as Attachment[]) : []
}

export function errorText(e: unknown, fallback: string): string {
  const m = (e as { response?: { data?: { message?: unknown } } })?.response?.data?.message
  return typeof m === "string" && m ? m : fallback
}
