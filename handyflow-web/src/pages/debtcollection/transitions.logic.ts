// Pure helper for the "Advance Status" picker.

export interface Allowed { controlled: boolean; statuses: string[] }

/** Statuses to offer. Controlled: only what the server allows. Otherwise everything except the current one and CLOSED, as before. */
export function statusChoices(all: string[], current: string, allowed: Allowed | undefined): string[] {
  if (allowed?.controlled) return all.filter(s => allowed.statuses.includes(s))
  return all.filter(s => s !== current && s !== "CLOSED")
}

export const CONTROLLED_NOTE = "Dispute, legal handover, write-off and close have their own actions, so they are not offered here. A case can only be settled when nothing is outstanding."
