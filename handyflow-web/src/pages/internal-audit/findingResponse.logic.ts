// Management's response to a finding: the positions on offer and the same length rules the server applies.

export const MIN_TEXT = 10, MIN_TEXT_WHEN_NOT_ACCEPTED = 20, MAX_TEXT = 2000
export const POSITIONS = [
  { value: "ACCEPTED", label: "Accepted" },
  { value: "PARTLY_ACCEPTED", label: "Partly accepted" },
  { value: "DISAGREED", label: "Disagreed" },
]

export const positionLabel = (p?: string | null) => POSITIONS.find(x => x.value === p)?.label ?? "No position recorded"

/** Null when the response can be sent. Partly accepting or disagreeing must say why. */
export function responseProblem(position: string, text: string): string | null {
  const n = text.trim().length
  const min = position === "ACCEPTED" || !position ? MIN_TEXT : MIN_TEXT_WHEN_NOT_ACCEPTED
  if (n < min) return min === MIN_TEXT ? `Write the response (at least ${MIN_TEXT} characters).` : `Say why management does not fully accept the finding (at least ${MIN_TEXT_WHEN_NOT_ACCEPTED} characters).`
  if (n > MAX_TEXT) return `The response must be at most ${MAX_TEXT} characters.`
  return null
}

export interface FindingResponseEntry {
  id: number; revision: number; position: string | null; positionLabel: string; response: string
  responderId: string | null; recordedBy: string | null; recordedAt: string
}

/** A finding can take a response while it is not closed. */
export const canRespond = (findingStatus: string) => findingStatus !== "CLOSED"
