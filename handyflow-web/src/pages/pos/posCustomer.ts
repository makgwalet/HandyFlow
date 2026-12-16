// Customer picker helpers (phase 3 C1). The picker only suggests; a typed name with no pick is sent exactly as before.

export interface CustomerPick { id: string; name: string; email?: string | null; phone?: string | null; blocked: boolean }

/** Suggestions are asked for only from two characters, so one letter never fires a search. */
export function searchable(text: string): string | null {
  const t = (text ?? "").trim()
  return t.length >= 2 ? t : null
}

/** A line to tell a person apart from another with the same name. */
export function pickDetail(c: CustomerPick): string {
  return [c.email, c.phone].filter(Boolean).join(" · ")
}

export function blockedNotice(c: CustomerPick | null | undefined): string {
  return c?.blocked ? "This customer is blocked in CRM. You can still sell; ask a manager if unsure." : ""
}

/** Editing the name after a pick drops the link: the box then holds a free name again. */
export function afterTyping(picked: CustomerPick | null, text: string): CustomerPick | null {
  return picked && picked.name === text ? picked : null
}
