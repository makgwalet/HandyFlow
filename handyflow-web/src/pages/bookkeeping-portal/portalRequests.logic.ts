// What a client types when answering the practice's request, and whether it can be sent.
export interface AnswerForm { answer: string; documentRef: string }

/** Null when the answer can go: something said, somewhere the document can be found, or a file already sent. */
export function answerProblem(f: AnswerForm, filesSent = 0): string | null {
  return f.answer.trim().length >= 2 || f.documentRef.trim().length > 0 || filesSent > 0 ? null : "Tell us what happened, attach a file, or tell us where we can find the document."
}

// The server checks all of this again; checking here only saves a wait.
export const MAX_FILE_BYTES = 10 * 1024 * 1024
export const MAX_FILES = 5
const EXTENSIONS = ["pdf", "png", "jpg", "jpeg", "doc", "docx", "xls", "xlsx"]

/** Null when the file looks acceptable to send. */
export function fileProblem(name: string, size: number, alreadySent: number): string | null {
  if (alreadySent >= MAX_FILES) return `You can send up to ${MAX_FILES} files for one request. Combine the rest into one PDF, or send them another way.`
  if (size <= 0) return "That file is empty."
  if (size > MAX_FILE_BYTES) return `That file is larger than ${MAX_FILE_BYTES / (1024 * 1024)} MB. Make it smaller and try again.`
  const ext = name.includes(".") ? name.slice(name.lastIndexOf(".") + 1).toLowerCase() : ""
  return EXTENSIONS.includes(ext) ? null : "Send a PDF, a photo (PNG or JPG), or a Word or Excel file."
}

export function fileSizeText(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export const answerBody = (f: AnswerForm) => ({ answer: f.answer.trim() || null, documentRef: f.documentRef.trim() || null })

export const openCount = (rows: { status: string }[]) => rows.filter(r => r.status === "OPEN").length

export const kindLabel = (k: string) => (k === "MISSING_DOCUMENT" ? "Document needed" : "Question")
