// Pure helpers for message templates. The placeholder rule mirrors the server's, which stays the final check.
export interface Template { id: string; code: string; templateVersion: number; channel: string; subject: string | null; body: string; latest: boolean; createdAt: string }

export const BUILT_IN = ["debtorName", "caseNumber", "totalOutstanding", "openedDate"]
export const TEMPLATE_CHANNELS = [{ value: "SMS", label: "SMS" }, { value: "EMAIL", label: "Email" }, { value: "LETTER", label: "Letter" }]
const PLACEHOLDER = /\{\{\s*([A-Za-z0-9_.]+)\s*}}/g

export function placeholders(text: string | null | undefined): string[] {
  const out: string[] = []
  for (const m of (text ?? "").matchAll(PLACEHOLDER)) if (!out.includes(m[1])) out.push(m[1])
  return out
}
/** Placeholders that are neither built in nor "custom."; a template with any of these cannot be published. */
export const unsupported = (text: string | null | undefined) => placeholders(text).filter(p => !BUILT_IN.includes(p) && !p.startsWith("custom."))

export interface TemplateForm { code: string; channel: string; subject: string; body: string }
export const EMPTY_TEMPLATE: TemplateForm = { code: "", channel: "SMS", subject: "", body: "" }

export function templateProblem(f: TemplateForm): string | null {
  if (!f.code.trim()) return "Enter a code, for example FIRST_REMINDER."
  if (!/^[A-Za-z0-9_-]+$/.test(f.code.trim())) return "The code can use letters, numbers, dashes and underscores only."
  if (!f.body.trim()) return "Enter the message text."
  if (f.channel === "EMAIL" && !f.subject.trim()) return "An email template needs a subject."
  const bad = [...unsupported(f.body), ...unsupported(f.subject)]
  if (bad.length) return `Not allowed: ${bad.map(b => `{{${b}}}`).join(", ")}. Use ${BUILT_IN.map(b => `{{${b}}}`).join(", ")} or {{custom.name}}.`
  return null
}

/** How the text would read for a sample case, so a typo in a placeholder is easy to see. Unknown or custom placeholders stay visible. */
export function preview(text: string, sample: Record<string, string> = { debtorName: "A. Debtor", caseNumber: "DC-0001", totalOutstanding: "R 1 250.00", openedDate: "1 Dec 2026" }): string {
  return text.replace(PLACEHOLDER, (all, name) => sample[name] ?? all)
}
