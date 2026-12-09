// What a client types when answering the practice's request, and whether it can be sent.
export interface AnswerForm { answer: string; documentRef: string }

/** Null when the answer can go: something said, or somewhere the document can be found. */
export function answerProblem(f: AnswerForm): string | null {
  return f.answer.trim().length >= 2 || f.documentRef.trim().length > 0 ? null : "Tell us what happened, or where we can find the document."
}

export const answerBody = (f: AnswerForm) => ({ answer: f.answer.trim() || null, documentRef: f.documentRef.trim() || null })

export const openCount = (rows: { status: string }[]) => rows.filter(r => r.status === "OPEN").length

export const kindLabel = (k: string) => (k === "MISSING_DOCUMENT" ? "Document needed" : "Question")
