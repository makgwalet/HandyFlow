// Custom fields and attached files on a quote or an invoice. The server does the real checking; this gives the answer before the round trip.
export interface CustomField { id: string; appliesTo: string; label: string; type: "TEXT" | "NUMBER" | "DATE"; required: boolean; print: boolean; sortOrder: number; active: boolean }
export interface AttachmentRow { id: string; fileName: string; contentType: string | null; sizeBytes: number; uploadedAt: string }

export const MAX_BYTES = 10 * 1024 * 1024
export const MAX_ATTACHMENTS = 10
const EXTENSIONS = ["pdf", "png", "jpg", "jpeg", "doc", "docx", "xls", "xlsx", "csv", "txt"]

export function readFields(d: unknown): CustomField[] {
  if (!Array.isArray(d)) return []
  return d.filter((f): f is CustomField => !!f && typeof f.id === "string" && typeof f.label === "string" && ["TEXT", "NUMBER", "DATE"].includes(f.type))
}

export function readValues(d: unknown): { fields: CustomField[]; values: Record<string, string> } {
  const v = d as { fields?: unknown; values?: unknown } | null | undefined
  const values: Record<string, string> = {}
  if (v && v.values && typeof v.values === "object") for (const [k, x] of Object.entries(v.values as Record<string, unknown>)) if (typeof x === "string") values[k] = x
  return { fields: readFields(v?.fields), values }
}

export function readAttachments(d: unknown): AttachmentRow[] {
  return Array.isArray(d) ? d.filter((a): a is AttachmentRow => !!a && typeof a.id === "string" && typeof a.fileName === "string") : []
}

export function valueError(f: Pick<CustomField, "type" | "label">, raw: string): string | null {
  const v = raw.trim()
  if (v === "") return null
  if (v.length > 200) return `${f.label} can be at most 200 characters.`
  if (f.type === "NUMBER" && !/^-?\d{1,12}(\.\d{1,4})?$/.test(v)) return `${f.label} must be a number.`
  if (f.type === "DATE" && (!/^\d{4}-\d{2}-\d{2}$/.test(v) || Number.isNaN(Date.parse(v)))) return `${f.label} must be a date.`
  return null
}

/** The first problem with the values, or null. A required field must have a value. */
export function valuesError(fields: CustomField[], values: Record<string, string>): string | null {
  for (const f of fields) {
    const v = (values[f.id] ?? "").trim()
    const m = valueError(f, v)
    if (m) return m
    if (f.required && v === "") return `${f.label} is required.`
  }
  return null
}

export function valuesPayload(fields: CustomField[], values: Record<string, string>): Record<string, string> {
  const out: Record<string, string> = {}
  for (const f of fields) { const v = (values[f.id] ?? "").trim(); if (v) out[f.id] = v }
  return out
}

export function fileError(f: { name: string; size: number }, already: number): string | null {
  const ext = f.name.includes(".") ? f.name.split(".").pop()!.toLowerCase() : ""
  if (f.size <= 0) return "The file is empty."
  if (f.size > MAX_BYTES) return "A file can be at most 10 MB."
  if (!EXTENSIONS.includes(ext)) return "Attach a PDF, image (PNG or JPG), Word, Excel, CSV or text file."
  if (already >= MAX_ATTACHMENTS) return `A document can have at most ${MAX_ATTACHMENTS} attachments.`
  return null
}

export function sizeLabel(n: number): string {
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(0)} KB`
  return `${(n / 1024 / 1024).toFixed(1)} MB`
}
