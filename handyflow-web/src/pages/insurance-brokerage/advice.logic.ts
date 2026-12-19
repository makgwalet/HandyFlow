// Wording and checks for needs and advice records. A record only: nothing is rated, suggested or checked against any standard. A saved record is
// never changed; a correction is a new entry that points at the original. The server decides; this saves a round trip.
export const KINDS = [["NEEDS", "Needs analysis"], ["ADVICE", "Advice given"]] as const
export const DECISIONS = [["ACCEPTED", "Accepted"], ["DECLINED", "Declined"], ["DEFERRED", "Put off for now"]] as const

export function labelOf(list: readonly (readonly [string, string])[], code: string | null): string {
  return list.find(([c]) => c === code)?.[1] ?? (code ?? "")
}

function looksLikeIdNumber(text: string): boolean {
  let run = 0
  for (const ch of text) {
    if (ch >= "0" && ch <= "9") { run++; if (run >= 13) return true }
    else if (ch !== " " && ch !== "-") run = 0
  }
  return false
}

export interface AdviceForm {
  kind: string; occurredOn: string; policyId: string; needsDiscussed: string; coverConsidered: string; adviceSummary: string; clientDecision: string; correctionNote: string
}

export function emptyAdvice(kind: string, today: string): AdviceForm {
  return { kind, occurredOn: today, policyId: "", needsDiscussed: "", coverConsidered: "", adviceSummary: "", clientDecision: "", correctionNote: "" }
}

/** The same checks the server makes. Dates are yyyy-mm-dd, so plain string comparison orders them. */
export function adviceProblem(f: AdviceForm, today: string, isCorrection: boolean): string | null {
  if (!f.kind) return "Choose needs analysis or advice"
  if (!f.occurredOn) return "Enter the date"
  if (f.occurredOn > today) return "The date cannot be in the future"
  if (f.kind === "NEEDS") {
    if (f.needsDiscussed.trim().length < 3) return "Say what was discussed"
  } else {
    if (f.adviceSummary.trim().length < 3) return "Say what advice was given"
    if (!f.clientDecision) return "Choose the client's decision"
  }
  if (f.needsDiscussed.trim().length > 2000) return "The needs text is too long"
  if (f.coverConsidered.trim().length > 1000) return "The cover considered is too long"
  if (f.adviceSummary.trim().length > 2000) return "The advice summary is too long"
  if (isCorrection) {
    if (f.correctionNote.trim().length < 3) return "Say what this corrects"
    if (f.correctionNote.trim().length > 500) return "The correction note is too long"
  }
  if ([f.needsDiscussed, f.coverConsidered, f.adviceSummary, f.correctionNote].some(looksLikeIdNumber)) return "Do not put identity numbers in a record"
  return null
}

/** Only the fields that belong to the kind are sent, so a needs record never carries advice text and the other way round. */
export function adviceRequest(clientId: string, f: AdviceForm, correctionOfId: string | null) {
  const txt = (s: string) => s.trim() || null
  const needs = f.kind === "NEEDS"
  return {
    clientId, kind: f.kind, occurredOn: f.occurredOn, policyId: f.policyId || null,
    needsDiscussed: needs ? txt(f.needsDiscussed) : null, coverConsidered: needs ? txt(f.coverConsidered) : null,
    adviceSummary: needs ? null : txt(f.adviceSummary), clientDecision: needs ? null : f.clientDecision || null,
    correctionOfId, correctionNote: correctionOfId ? txt(f.correctionNote) : null,
  }
}

/** A form to correct an earlier record: the same kind, the old text to start from, and a fresh date. */
export function correctionStart(r: { kind: string; policyId: string | null; needsDiscussed: string | null; coverConsidered: string | null; adviceSummary: string | null; clientDecision: string | null }, today: string): AdviceForm {
  return {
    kind: r.kind, occurredOn: today, policyId: r.policyId ?? "", needsDiscussed: r.needsDiscussed ?? "", coverConsidered: r.coverConsidered ?? "",
    adviceSummary: r.adviceSummary ?? "", clientDecision: r.clientDecision ?? "", correctionNote: "",
  }
}

/** What to show next to a record: it corrects another, has been corrected, or stands as it was. */
export function standingText(r: { correctionOfId: string | null; correctionCount: number }): string {
  if (r.correctionOfId) return "Corrects an earlier record"
  if (r.correctionCount > 0) return r.correctionCount === 1 ? "Corrected once" : `Corrected ${r.correctionCount} times`
  return ""
}

export function recordsLine(rows: { kind: string }[]): string {
  if (rows.length === 0) return "No records yet."
  const needs = rows.filter(r => r.kind === "NEEDS").length
  return `${needs} needs ${needs === 1 ? "record" : "records"} and ${rows.length - needs} advice ${rows.length - needs === 1 ? "record" : "records"}.`
}
