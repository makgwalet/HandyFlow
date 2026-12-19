// Wording and checks for the people around a client and for client groups. The server checks everything again; this only saves a round
// trip. No identity number is ever asked for here.

export const PERSON_ROLES = [
  ["CONTACT", "Contact"], ["DIRECTOR", "Director"], ["SHAREHOLDER", "Shareholder"], ["BENEFICIAL_OWNER", "Beneficial owner"],
  ["TRUSTEE", "Trustee"], ["PARTNER", "Partner"], ["AUTHORISED_REPRESENTATIVE", "Authorised representative"],
  ["SPOUSE", "Spouse or partner"], ["DEPENDANT", "Dependant"], ["OTHER", "Other"],
] as const
export const CHANNELS = [["EMAIL", "Email"], ["PHONE", "Phone call"], ["WHATSAPP", "WhatsApp"], ["SMS", "SMS"]] as const
export const GROUP_TYPES = [["FAMILY", "Family"], ["COMPANY_GROUP", "Company group"], ["OTHER", "Other"]] as const
export const GROUP_ROLES = [["PRINCIPAL", "Principal"], ["MEMBER", "Member"], ["HOLDING_COMPANY", "Holding company"], ["SUBSIDIARY", "Subsidiary"]] as const

export function labelFor(list: readonly (readonly [string, string])[], code: string | null | undefined): string {
  return list.find(([c]) => c === code)?.[1] ?? "Other"
}

export interface PersonForm { fullName: string; role: string; email: string; phone: string; preferredChannel: string; notes: string }

/** The first thing wrong with a person's details, or null when they can be saved. */
export function personProblem(f: PersonForm): string | null {
  if (!f.fullName.trim()) return "Enter the person's name"
  if (f.fullName.trim().length > 200) return "The name is too long"
  if (!PERSON_ROLES.some(([c]) => c === f.role)) return "Choose how this person relates to the client"
  const e = f.email.trim()
  if (e && (e.length > 200 || /\s/.test(e) || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e))) return "Enter a valid email address"
  const p = f.phone.trim()
  if (p && (p.length > 30 || !/^[0-9+()\- ]+$/.test(p))) return "Enter a valid phone number"
  if (f.notes.length > 1000) return "The notes are too long"
  return null
}

/** The line shown under a person's name: how to reach them. */
export function reachLine(p: { email?: string | null; phone?: string | null; preferredChannel?: string | null }): string {
  const parts = [p.email, p.phone].filter((x): x is string => !!x)
  if (p.preferredChannel) parts.push(`prefers ${labelFor(CHANNELS, p.preferredChannel).toLowerCase()}`)
  return parts.join(" · ")
}

/** A short summary of a group's members for a list, naming each client and the role it plays. */
export function memberLine(m: { clientName: string; memberRole: string }): string {
  return `${m.clientName} (${labelFor(GROUP_ROLES, m.memberRole).toLowerCase()})`
}
