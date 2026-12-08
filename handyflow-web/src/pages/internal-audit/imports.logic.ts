// Importing journals or bank payments from a CSV file. The server reads every row and decides; this only helps a person get the file right.

export interface Batch { id: string; kind: string; fileName: string; rows: number; note: string | null; importedBy: string; importedAt: string }
export interface BatchesView { batches: Batch[]; notice: string }
export interface Sample { rowNo: number; date: string; number: string | null; amount: string; type: string | null; description: string | null; reference: string | null }
export interface Preview { ok: boolean; rows: number; errors: string[]; tooManyErrors: boolean; samples: Sample[] }

export const MAX_CHARS = 2_000_000
export const KINDS = ["BANK", "JOURNAL"] as const
const KIND_LABELS: Record<string, string> = { BANK: "Bank payments", JOURNAL: "Journals" }
export const kindLabel = (k: string) => KIND_LABELS[k] ?? k

export const COLUMN_HELP: Record<string, string> = {
  BANK: "Columns: date (2026-03-31), amount (above 0), description, reference, type (DEBIT or CREDIT; blank means DEBIT).",
  JOURNAL: "Columns: date (2026-03-31), amount (above 0), number, description, reference.",
}

export const fileProblem = (name: string, size: number): string | null => {
  if (!name) return "Choose a file."
  if (!/\.csv$/i.test(name)) return "The file must be a .csv file."
  return size > MAX_CHARS ? "The file is too large (2 million characters at most)." : null
}

export const previewText = (p: Preview) => {
  if (p.ok) return `${p.rows} row${p.rows === 1 ? "" : "s"} read, no problems. Nothing is imported until you choose Import.`
  const n = p.errors.length
  return `${n} problem${n === 1 ? "" : "s"} found${p.tooManyErrors ? " (stopped at the first ones)" : ""}. Fix the file and check it again; nothing was imported.`
}

export const batchText = (b: Batch) => `${kindLabel(b.kind)} · ${b.fileName} · ${b.rows} row${b.rows === 1 ? "" : "s"} · ${b.importedBy}, ${b.importedAt.slice(0, 10)}`

export const sampleText = (s: Sample) => [`Row ${s.rowNo}`, s.date, s.amount, s.type, s.number, s.description].filter(Boolean).join(" · ")
