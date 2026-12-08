// Wording and input checks for committee acknowledgements and questions. Limits match the server (V1145).

export const MIN_TEXT = 10
export const MAX_TEXT = 1000

export interface ResponseRow { id: string; reportId: string; userId: string; name: string; kind: "ACKNOWLEDGED" | "QUESTION"; body: string | null; answer: string | null; answeredAt: string | null; createdAt: string }
export interface Overview { meetingId: string; reportsInPack: number; acknowledgedByMe: number; unacknowledgedByMe: number; openQuestions: number; myAcknowledged: string[]; responses: ResponseRow[] }

const lenProblem = (text: string, what: string) => {
  const n = text.trim().length
  return n < MIN_TEXT || n > MAX_TEXT ? `Write the ${what} in ${MIN_TEXT} to ${MAX_TEXT} characters.` : null
}
export const questionProblem = (text: string) => lenProblem(text, "question")
export const answerProblem = (text: string) => lenProblem(text, "answer")

export const questionsFor = (o: Overview | undefined, reportId: string) => (o?.responses ?? []).filter(r => r.kind === "QUESTION" && r.reportId === reportId)
export const acknowledgedBy = (o: Overview | undefined, reportId: string) => (o?.responses ?? []).filter(r => r.kind === "ACKNOWLEDGED" && r.reportId === reportId).map(r => r.name)
export const hasAcknowledged = (o: Overview | undefined, reportId: string) => !!o?.myAcknowledged.includes(reportId)

/** One line above the pack: where the signed-in member stands. */
export const standingText = (o: Overview | undefined): string | null => {
  if (!o || o.reportsInPack === 0) return null
  const ack = o.unacknowledgedByMe === 0 ? "You have acknowledged every report in the pack." : `You have acknowledged ${o.acknowledgedByMe} of ${o.reportsInPack} reports.`
  const q = o.openQuestions === 0 ? "" : o.openQuestions === 1 ? " 1 question is waiting for an answer." : ` ${o.openQuestions} questions are waiting for an answer.`
  return ack + q
}

/** Responses are taken until the meeting is cancelled. */
export const canRespond = (meetingStatus: string) => meetingStatus !== "CANCELLED"
