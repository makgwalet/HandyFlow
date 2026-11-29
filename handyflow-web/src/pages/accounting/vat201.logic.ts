// The VAT201 return for a VAT period: what the preparer enters, the SARS boxes, and what blocks closing.
// The server works the boxes out (Vat201Rules); this only reads what the person types and lays the result out.
//
// The ledger is the source of truth. Entries describe it: allocations say which part of the VAT already in the books belongs
// to a special box; gross-ups are amounts the books netted against the other side, which SARS wants shown gross.

export const ENTRY_KEYS = ["box1", "box1A", "box2", "box2A", "box3", "box5", "box7", "box10", "box12",
  "box14", "box14A", "box15A", "box16", "box17", "box18"] as const
export type EntryKey = typeof ENTRY_KEYS[number]
export type Entries = Record<EntryKey, number | null>
export type EntryForm = Record<EntryKey, string>

export interface Boxes {
  b1: number; b1A: number; b2: number; b2A: number; b3: number; b4: number; b4A: number
  b5: number; b6: number; b7: number; b8: number; b9: number; b10: number; b11: number; b12: number; b13: number
  b14: number; b14A: number; b15: number; b15A: number; b16: number; b17: number; b18: number; b19: number; b20: number
}

export interface Vat201Return {
  periodId: string; periodStart: string; periodEnd: string; status: string; ratePercent: number
  ledgerOutputVat: number; ledgerInputVat: number; entries: Entries; boxes: Boxes
  problems: string[]; warnings: string[]; closeProblems: string[]; attachedAt: string | null; closedAt: string | null
}

export interface FieldMeta { key: EntryKey; box: string; title: string; hint: string; group: "output" | "input" }

export const FIELDS: FieldMeta[] = [
  { key: "box1", box: "1", title: "Standard rate supplies (excluding capital goods and accommodation)", hint: "VAT-inclusive value. Leave blank to work it back from box 4", group: "output" },
  { key: "box1A", box: "1A", title: "Standard rate: capital goods and/or services", hint: "VAT-inclusive value. Its VAT is taken out of the output VAT in the ledger", group: "output" },
  { key: "box2", box: "2", title: "Zero rate (excluding goods exported)", hint: "Value. Not in the ledger: enter it", group: "output" },
  { key: "box2A", box: "2A", title: "Zero rate: exported goods", hint: "Value. Not in the ledger: enter it", group: "output" },
  { key: "box3", box: "3", title: "Exempt and non-supplies", hint: "Value. Not in the ledger: enter it", group: "output" },
  { key: "box5", box: "5", title: "Accommodation: full period over 28 days", hint: "VAT-exclusive value. 60% of it is taxed", group: "output" },
  { key: "box7", box: "7", title: "Accommodation: full period of 28 days or less", hint: "VAT-exclusive value", group: "output" },
  { key: "box10", box: "10", title: "Change in use and export of second-hand goods", hint: "VAT-inclusive value. Its VAT is taken out of the output VAT in the ledger", group: "output" },
  { key: "box12", box: "12", title: "Other and imported services", hint: "VAT the books netted against input VAT (credit notes received, debit notes issued). Added to both sides", group: "output" },
  { key: "box14", box: "14", title: "Capital goods and/or services supplied to you", hint: "VAT. Taken out of the input VAT in the ledger", group: "input" },
  { key: "box14A", box: "14A", title: "Capital goods imported by you", hint: "VAT. Taken out of the input VAT in the ledger", group: "input" },
  { key: "box15A", box: "15A", title: "Other goods imported by you (not capital goods)", hint: "VAT. Taken out of the input VAT in the ledger", group: "input" },
  { key: "box16", box: "16", title: "Change in use", hint: "VAT. Taken out of the input VAT in the ledger", group: "input" },
  { key: "box17", box: "17", title: "Bad debts", hint: "VAT the books netted against output VAT. Added to both sides", group: "input" },
  { key: "box18", box: "18", title: "Other (credit notes issued, debit notes received)", hint: "VAT the books netted against output VAT. Added to both sides", group: "input" },
]

export const emptyForm = (): EntryForm => Object.fromEntries(ENTRY_KEYS.map(k => [k, ""])) as EntryForm

const fixed = (n: number) => (Math.round(n * 100) / 100).toFixed(2)

/** The text boxes for what was saved: blank for nothing, otherwise rand and cents. */
export function formFromEntries(e: Partial<Entries> | null | undefined): EntryForm {
  const form = emptyForm()
  for (const k of ENTRY_KEYS) {
    const v = e?.[k]
    form[k] = v == null ? "" : fixed(v)
  }
  return form
}

export type Parsed = { ok: true; value: number | null } | { ok: false; problem: string }

/** Blank is nothing. Otherwise rand and cents, not negative. Accepts "1 150,50" and "1150.50". */
export function parseEntry(text: string): Parsed {
  const t = text.trim().replace(/\s+/g, "").replace(",", ".")
  if (t === "") return { ok: true, value: null }
  if (!/^\d+(\.\d+)?$/.test(t)) return { ok: false, problem: "must be an amount in rand, not negative" }
  const decimals = t.includes(".") ? t.split(".")[1].replace(/0+$/, "").length : 0
  if (decimals > 2) return { ok: false, problem: "is in rand and cents: use at most 2 decimal places" }
  const value = Number(t)
  if (!Number.isFinite(value) || value >= 1e13) return { ok: false, problem: "is too large" }
  return { ok: true, value }
}

/** The first thing wrong with what was typed, naming the box, or null. */
export function formProblem(form: EntryForm): string | null {
  for (const f of FIELDS) {
    const p = parseEntry(form[f.key])
    if (!p.ok) return `Box ${f.box} ${p.problem}`
  }
  return null
}

/** What goes to the server: blank is null. Only call when formProblem is null. */
export function payloadFromForm(form: EntryForm): Entries {
  const out = {} as Entries
  for (const k of ENTRY_KEYS) {
    const p = parseEntry(form[k])
    out[k] = p.ok ? p.value : null
  }
  return out
}

/** True when what is typed differs from what is saved. */
export function isDirty(form: EntryForm, saved: Partial<Entries> | null | undefined): boolean {
  const a = formFromEntries(saved)
  return ENTRY_KEYS.some(k => {
    const x = parseEntry(form[k]), y = parseEntry(a[k])
    const xv = x.ok ? x.value : form[k], yv = y.ok ? y.value : a[k]
    return xv !== yv
  })
}

export interface BoxRow { box: string; title: string; kind: "value" | "vat"; key: keyof Boxes; total?: boolean }

export const BOX_ROWS: BoxRow[] = [
  { box: "1", title: "Standard rate (excluding capital goods and/or services and accommodation)", kind: "value", key: "b1" },
  { box: "1A", title: "Standard rate (only capital goods and/or services)", kind: "value", key: "b1A" },
  { box: "2", title: "Zero rate (excluding goods exported)", kind: "value", key: "b2" },
  { box: "2A", title: "Zero rate (only exported goods)", kind: "value", key: "b2A" },
  { box: "3", title: "Exempt and non-supplies", kind: "value", key: "b3" },
  { box: "4", title: "Output VAT on box 1", kind: "vat", key: "b4" },
  { box: "4A", title: "Output VAT on box 1A", kind: "vat", key: "b4A" },
  { box: "5", title: "Supply of accommodation over 28 days", kind: "value", key: "b5" },
  { box: "6", title: "60% of box 5", kind: "value", key: "b6" },
  { box: "7", title: "Accommodation of 28 days or less", kind: "value", key: "b7" },
  { box: "8", title: "Box 6 + box 7", kind: "value", key: "b8" },
  { box: "9", title: "Output VAT on accommodation", kind: "vat", key: "b9" },
  { box: "10", title: "Change in use and export of second-hand goods", kind: "value", key: "b10" },
  { box: "11", title: "Output VAT on box 10", kind: "vat", key: "b11" },
  { box: "12", title: "Other and imported services", kind: "vat", key: "b12" },
  { box: "13", title: "Total output tax", kind: "vat", key: "b13", total: true },
  { box: "14", title: "Capital goods and/or services supplied to you", kind: "vat", key: "b14" },
  { box: "14A", title: "Capital goods imported by you", kind: "vat", key: "b14A" },
  { box: "15", title: "Other goods and/or services supplied to you (not capital goods)", kind: "vat", key: "b15" },
  { box: "15A", title: "Other goods imported by you (not capital goods)", kind: "vat", key: "b15A" },
  { box: "16", title: "Change in use", kind: "vat", key: "b16" },
  { box: "17", title: "Bad debts", kind: "vat", key: "b17" },
  { box: "18", title: "Other", kind: "vat", key: "b18" },
  { box: "19", title: "Total input tax", kind: "vat", key: "b19", total: true },
  { box: "20", title: "VAT payable / refundable (box 13 less box 19)", kind: "vat", key: "b20", total: true },
]

/** "Payable to SARS" or "Refund from SARS" for box 20. */
export const payableText = (b20: number): string => (b20 >= 0 ? "Payable to SARS" : "Refund from SARS")

/** Why a reopen cannot be sent yet, or null. The server checks the same rule. */
export function reopenProblem(reason: string): string | null {
  const t = reason.trim()
  if (t.length < 10) return "Say why (at least 10 characters)"
  if (t.length > 500) return "Keep the reason to 500 characters"
  return null
}
