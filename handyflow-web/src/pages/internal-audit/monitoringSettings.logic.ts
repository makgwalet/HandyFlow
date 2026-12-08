// Monitoring settings screen: turning the saved values into a form and back, and the checks the server applies. The server decides.

export interface RuleView { code: string; description: string; enabled: boolean }
export interface SavedSettings { threshold: number | null; backdatedDays: number | null; duplicateWindowDays: number | null; lookbackDays: number | null; disabledRules: string[] }
export interface SettingsView { saved: SavedSettings; builtInThreshold: number; builtInBackdatedDays: number; builtInDuplicateWindowDays: number; builtInLookbackDays: number; rules: RuleView[] }
export interface Form { threshold: string; backdatedDays: string; duplicateWindowDays: string; lookbackDays: string; off: string[] }

const s = (n: number | null) => (n == null ? "" : String(n))
export const toForm = (v: SettingsView): Form => ({
  threshold: s(v.saved.threshold), backdatedDays: s(v.saved.backdatedDays), duplicateWindowDays: s(v.saved.duplicateWindowDays), lookbackDays: s(v.saved.lookbackDays),
  off: v.rules.filter(r => !r.enabled).map(r => r.code).sort(),
})

const wholeProblem = (text: string, min: number, max: number, what: string): string | null => {
  const t = text.trim()
  if (t === "") return null
  if (!/^\d+$/.test(t)) return `${what}: enter a whole number.`
  const n = Number(t)
  return n < min || n > max ? `${what} must be ${min} to ${max}.` : null
}

/** Null when the form can be saved. An empty box means "use the built-in value". */
export const formProblem = (f: Form): string | null => {
  const t = f.threshold.trim()
  if (t !== "") {
    const n = Number(t)
    if (!Number.isFinite(n) || n <= 0) return "The amount threshold must be above 0."
    if (n > 1_000_000_000) return "The amount threshold can be at most 1,000,000,000."
  }
  return wholeProblem(f.backdatedDays, 1, 365, "Backdated days") ?? wholeProblem(f.duplicateWindowDays, 0, 30, "Duplicate window") ?? wholeProblem(f.lookbackDays, 1, 400, "Look-back")
}

const num = (t: string) => (t.trim() === "" ? null : Number(t))
export const toRequest = (f: Form) => ({
  threshold: num(f.threshold), backdatedDays: num(f.backdatedDays), duplicateWindowDays: num(f.duplicateWindowDays), lookbackDays: num(f.lookbackDays), disabledRules: [...f.off].sort(),
})

export const sameAsSaved = (f: Form, v: SettingsView) => JSON.stringify(f) === JSON.stringify(toForm(v))
export const toggleRule = (f: Form, code: string, on: boolean): Form => ({ ...f, off: on ? f.off.filter(c => c !== code) : [...new Set([...f.off, code])].sort() })
export const rulesOffText = (f: Form) => (f.off.length === 0 ? "Every rule is on." : `${f.off.length} rule${f.off.length === 1 ? " is" : "s are"} switched off. They raise no new alerts; alerts already raised are kept.`)
