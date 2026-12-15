import type { Rulebook, RulebookContact, RulebookFaq, RulebookSave, RulebookStatus } from "../../types/bookingAgency.types"

export const MAX_GREETING = 600
export const MAX_CLOSING = 600
export const MAX_RULES = 3000
export const MAX_FAQS = 30
export const MAX_CONTACTS = 10
export const MAX_QUESTION = 200
export const MAX_ANSWER = 1000

export interface RulebookForm { greeting: string; closing: string; bookingRules: string; faqs: RulebookFaq[]; contacts: RulebookContact[] }

export const emptyFaq = (): RulebookFaq => ({ question: "", answer: "" })
export const emptyContact = (): RulebookContact => ({ name: "", role: "", phone: "", email: "", when: "" })
export const emptyRulebookForm = (): RulebookForm => ({ greeting: "", closing: "", bookingRules: "", faqs: [], contacts: [] })

/** The form a version opens into. */
export function formFrom(r: Pick<Rulebook, "greeting" | "closing" | "bookingRules" | "faqs" | "contacts"> | null | undefined): RulebookForm {
  if (!r) return emptyRulebookForm()
  return { greeting: r.greeting, closing: r.closing, bookingRules: r.bookingRules, faqs: r.faqs.map(f => ({ ...f })), contacts: r.contacts.map(c => ({ ...c })) }
}

/** What is sent: trimmed, completely blank rows left out (the server does the same). */
export function rulebookRequest(f: RulebookForm): RulebookSave {
  const t = (s: string) => s.trim()
  return {
    greeting: t(f.greeting), closing: t(f.closing), bookingRules: t(f.bookingRules),
    faqs: f.faqs.map(x => ({ question: t(x.question), answer: t(x.answer) })).filter(x => x.question || x.answer),
    contacts: f.contacts.map(c => ({ name: t(c.name), role: t(c.role), phone: t(c.phone), email: t(c.email), when: t(c.when) }))
      .filter(c => c.name || c.role || c.phone || c.email || c.when),
  }
}

/** The server's checks in the server's words, so the person sees a problem before saving. Null when it can be saved. */
export function rulebookError(form: RulebookForm): string | null {
  const f = rulebookRequest(form)
  if (f.greeting.length > MAX_GREETING) return `The greeting is too long (most ${MAX_GREETING} characters).`
  if (f.closing.length > MAX_CLOSING) return `The closing is too long (most ${MAX_CLOSING} characters).`
  if (f.bookingRules.length > MAX_RULES) return `The booking rules are too long (most ${MAX_RULES} characters).`
  if (f.faqs.length > MAX_FAQS) return `At most ${MAX_FAQS} questions and answers.`
  for (const [i, q] of f.faqs.entries()) {
    if (!q.question || !q.answer) return `Question ${i + 1} needs both a question and an answer.`
    if (q.question.length > MAX_QUESTION) return `Question ${i + 1} is too long (most ${MAX_QUESTION} characters).`
    if (q.answer.length > MAX_ANSWER) return `The answer to question ${i + 1} is too long (most ${MAX_ANSWER} characters).`
  }
  if (f.contacts.length > MAX_CONTACTS) return `At most ${MAX_CONTACTS} contacts.`
  for (const [i, c] of f.contacts.entries()) {
    if (!c.name) return `Contact ${i + 1} needs a name.`
    if (!c.phone && !c.email) return `Contact ${i + 1} (${c.name}) needs a phone number or an email address.`
    if (c.name.length > 100 || c.role.length > 100 || c.when.length > 200 || c.phone.length > 50) return `Contact ${i + 1} has a field that is too long.`
    if (c.email && (c.email.length > 255 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(c.email))) return `The email address of contact ${i + 1} does not look right.`
  }
  return null
}

/** Before the client is asked: as above, and a greeting is needed. */
export function rulebookSendError(f: RulebookForm): string | null {
  return rulebookError(f) ?? (f.greeting.trim() ? null : "Write the greeting agents use when they answer for this client.")
}

export const canEditRulebook = (s: RulebookStatus) => s === "DRAFT" || s === "CHANGES_ASKED"
export const canSendRulebook = canEditRulebook
export const canWithdrawRulebook = (s: RulebookStatus) => s === "SENT"
export const canAgreeRulebook = (s: RulebookStatus) => s === "DRAFT" || s === "SENT" || s === "CHANGES_ASKED"

export function statusLabel(s: RulebookStatus): string {
  switch (s) {
    case "DRAFT": return "Draft"
    case "SENT": return "Waiting for the client"
    case "CHANGES_ASKED": return "Client asked for changes"
    case "APPROVED": return "Approved"
    case "SUPERSEDED": return "Replaced"
  }
}

/** Who approved it and how, in one line. */
export function decisionLine(r: Pick<Rulebook, "decidedAt" | "decidedBy" | "decidedVia">, fmt: (d: string | null) => string): string {
  if (!r.decidedAt) return ""
  const who = r.decidedBy ? ` by ${r.decidedBy}` : ""
  const how = r.decidedVia === "STAFF" ? " (recorded by our staff)" : r.decidedVia === "PORTAL" ? " in the portal" : ""
  return `Approved${who}${how}, ${fmt(r.decidedAt)}`
}

/** True when the form differs from what was last saved. */
export function isChanged(form: RulebookForm, saved: RulebookForm): boolean {
  return JSON.stringify(rulebookRequest(form)) !== JSON.stringify(rulebookRequest(saved))
}
