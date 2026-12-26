// src/pages/settings/paymentEvents.logic.ts
//
// Payment notification endpoints and the queue of events received (patches 1013 and 1014): wording, tones and the checks the screen makes before it
// asks the server. The server checks again. The token and signing secret are shown once, when an endpoint is made or its secret replaced.
export const PAYMENT_EVENTS_URL = "/api/v1/platform/payment-events"

export interface EndpointView {
  id: string; provider: string; label: string; tokenPrefix: string; scheme: string; signatureHeader: string; timestampHeader?: string | null
  eventIdPath: string; typePath?: string | null; referencePath?: string | null; status: string; createdAt?: string | null; revokedAt?: string | null
  lastReceivedAt?: string | null; rejectedCount: number; lastRejectedAt?: string | null
  approvedAt?: string | null; newSecretWaiting?: boolean; newSecretAskedBy?: string | null; createdBy?: string | null
  statusPath?: string | null; amountPath?: string | null; amountInCents?: boolean; paidValues?: string | null; failedValues?: string | null; refundValues?: string | null
}
export interface CreatedEndpoint { endpoint: EndpointView; callbackToken?: string | null; signingSecret: string }
export interface EventRow {
  id: string; endpointId: string; provider: string; providerEventId: string; eventType?: string | null; paymentReference?: string | null; bodySha256: string
  receivedAt?: string | null; handling: string; conflictCount: number; handledBy?: string | null; handledAt?: string | null; handledNote?: string | null
  matchedModule?: string | null; matchNote?: string | null; bodyClearedAt?: string | null
}
export interface Proposal { kind: string; text: string; amount?: number | null }
export interface EventDetail { event: EventRow; redactedBody?: string | null; lastConflictSha256?: string | null; proposal?: Proposal | null }

export const BODY = "HMAC_SHA256_BODY", TIMESTAMPED = "HMAC_SHA256_TIMESTAMPED"
export const NOTE_MIN = 10, NOTE_MAX = 500, LABEL_MAX = 100

export const RECEIVE_PATH = "/api/v1/public/payment-events/"
export const receivePath = (token: string) => RECEIVE_PATH + token
export const INTAKE_NOTE = "HandyFlow receives payment notifications only when the platform owner has switched the receiver on; it is off until then, and every call is refused. You can set up endpoints and read the queue ahead of time. Nothing here pays, refunds or posts anything."
export const SECRET_NOTE = "Copy these now. They are not shown again. Give the token and the secret only to the payment provider."
export const APPROVAL_NOTE = "This does not work yet: a second person must approve it first. Whoever asked for it cannot approve it."
export const ROTATE_NOTE = "The new secret works only after a second person approves it. The old secret keeps working until then. Give the provider the new secret once it is approved."
export const CLOSE_NOTE = "Closing an event only records what a person did. It does not pay, refund or post anything."

const PROVIDER = /^[A-Z][A-Z0-9_]{1,29}$/
const HEADER = /^[A-Za-z][A-Za-z0-9-]{1,63}$/
const PATH = /^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*){0,5}$/

export interface EndpointForm { provider: string; label: string; scheme: string; signatureHeader: string; timestampHeader: string; eventIdPath: string; typePath: string; referencePath: string }
export const EMPTY_FORM: EndpointForm = { provider: "", label: "", scheme: BODY, signatureHeader: "", timestampHeader: "", eventIdPath: "", typePath: "", referencePath: "" }

/** Null when the form can be sent. Mirrors the server's checks. */
export function endpointProblem(f: EndpointForm): string | null {
  if (!PROVIDER.test(f.provider.trim())) return "The provider code must be capital letters, digits or underscores, starting with a letter (for example PAYFAST)."
  const label = f.label.trim()
  if (!label || label.length > LABEL_MAX) return `Give the endpoint a name of up to ${LABEL_MAX} characters.`
  if (!HEADER.test(f.signatureHeader.trim())) return "Give the name of the header that carries the signature (letters, digits and dashes)."
  const ts = f.scheme === TIMESTAMPED
  if (ts && !HEADER.test(f.timestampHeader.trim())) return "This scheme needs the name of the header that carries the time."
  if (ts && f.timestampHeader.trim().toLowerCase() === f.signatureHeader.trim().toLowerCase()) return "The time header and the signature header must be different."
  if (!PATH.test(f.eventIdPath.trim())) return "Give the field that holds the provider's event ID, like data.id."
  if (f.typePath.trim() && !PATH.test(f.typePath.trim())) return "The event type field must be like type or data.type."
  if (f.referencePath.trim() && !PATH.test(f.referencePath.trim())) return "The payment reference field must be like data.reference."
  return null
}

export function endpointBody(f: EndpointForm) {
  const ts = f.scheme === TIMESTAMPED
  return { provider: f.provider.trim(), label: f.label.trim(), scheme: f.scheme, signatureHeader: f.signatureHeader.trim(), timestampHeader: ts ? f.timestampHeader.trim() : null,
    eventIdPath: f.eventIdPath.trim(), typePath: f.typePath.trim() || null, referencePath: f.referencePath.trim() || null }
}

export const schemeLabel = (s: string) => s === TIMESTAMPED ? "Signed with a time" : s === BODY ? "Signed body" : s
export const canChange = (e: Pick<EndpointView, "status" | "newSecretWaiting">) => e.status === "ACTIVE" && !e.newSecretWaiting
export const canRevoke = (e: Pick<EndpointView, "status">) => e.status !== "REVOKED"
export const canApprove = (e: Pick<EndpointView, "status" | "newSecretWaiting">) => e.status === "PENDING_APPROVAL" || (e.status === "ACTIVE" && !!e.newSecretWaiting)

/** What an endpoint is shown as: waiting for a second person, with a waiting new secret, active or revoked. */
export function endpointState(e: Pick<EndpointView, "status" | "newSecretWaiting">): { label: string; tone: "ok" | "warn" | "bad" | "muted" } {
  if (e.status === "REVOKED") return { label: "Revoked", tone: "muted" }
  if (e.status === "PENDING_APPROVAL") return { label: "Waiting for a second person", tone: "warn" }
  if (e.newSecretWaiting) return { label: "Active · new secret waiting for a second person", tone: "warn" }
  return { label: "Active", tone: "ok" }
}

export const HANDLING: Record<string, { label: string; tone: "ok" | "warn" | "bad" | "muted" }> = {
  RECEIVED: { label: "Received", tone: "muted" }, MATCHED: { label: "Matched", tone: "ok" }, UNMATCHED: { label: "Not matched", tone: "warn" }, FAILED: { label: "Failed", tone: "bad" },
  CONTRADICTORY: { label: "Contradicts an earlier copy", tone: "bad" }, DONE: { label: "Handled by hand", tone: "ok" }, IGNORED: { label: "Ignored", tone: "muted" },
}
export const handlingLabel = (h: string) => HANDLING[h]?.label ?? h.toLowerCase()
export const handlingTone = (h: string) => HANDLING[h]?.tone ?? "muted"
export const isOpen = (h: string) => h !== "DONE" && h !== "IGNORED"

/** The views of the queue: "" is what needs a person (the server's default). */
export const QUEUE_VIEWS: { value: string; label: string }[] = [
  { value: "", label: "Needs a person" }, { value: "RECEIVED", label: "Received" }, { value: "MATCHED", label: "Matched" }, { value: "DONE", label: "Handled by hand" }, { value: "IGNORED", label: "Ignored" },
]
export const eventsUrl = (handling: string) => `${PAYMENT_EVENTS_URL}/events${handling ? `?handling=${encodeURIComponent(handling)}` : ""}`

/** Null when an event can be closed with this outcome and note. */
export function closeProblem(handling: string, outcome: string, note: string): string | null {
  if (!isOpen(handling)) return "This event has already been closed."
  if (outcome !== "DONE" && outcome !== "IGNORED") return "Choose how it was dealt with."
  const n = note.trim()
  if (n.length < NOTE_MIN) return `Say what was done, in at least ${NOTE_MIN} characters.`
  if (n.length > NOTE_MAX) return `The note can be at most ${NOTE_MAX} characters.`
  if (/[0-9]{13}/.test(n)) return "Do not type ID, card or account numbers in the note."
  return null
}

export const MATCH_NOTE = "Matching only records which part of HandyFlow owns a payment notification. It does not pay, refund, change a booking or post anything. Event ticket payments are recognised by the provider reference HandyFlow stored for them; anything else is shown as not matched."
export interface MatchSummary { matched: number; unmatched: number; retry: number; failed: number }
export const matchSummaryText = (s: MatchSummary) =>
  s.matched + s.unmatched + s.retry + s.failed === 0 ? "No new events to match."
    : `${s.matched} matched, ${s.unmatched} not matched` + (s.retry ? `, ${s.retry} to try again` : "") + (s.failed ? `, ${s.failed} failed` : "") + "."
/** What the event says about its match: the module that owns it, or why it was not matched. Empty when there is nothing to say. */
export const matchText = (e: Pick<EventRow, "matchedModule" | "matchNote">) => e.matchedModule ? `matched to ${e.matchedModule}` : (e.matchNote ?? "")

export const MAPPING_NOTE = "Say where in this provider's notifications to find the payment status and the amount, and which status words mean paid, failed or refund. This only lets HandyFlow show a person what a matched notification would mean. It never changes a payment."
export const PROPOSAL_NOTE = "Proposed only: nothing has been applied to the payment."
export interface MappingForm { statusPath: string; amountPath: string; amountInCents: boolean; paidValues: string; failedValues: string; refundValues: string }
export const mappingForm = (e: Pick<EndpointView, "statusPath" | "amountPath" | "amountInCents" | "paidValues" | "failedValues" | "refundValues">): MappingForm => ({
  statusPath: e.statusPath ?? "", amountPath: e.amountPath ?? "", amountInCents: !!e.amountInCents, paidValues: e.paidValues ?? "", failedValues: e.failedValues ?? "", refundValues: e.refundValues ?? "",
})
/** Null when the mapping can be sent. The server checks it again. */
export function mappingProblem(f: MappingForm): string | null {
  const status = f.statusPath.trim()
  const any = [f.paidValues, f.failedValues, f.refundValues].some(v => v.trim() !== "")
  if (status === "" && any) return "Give the status field the words belong to."
  if (status !== "" && f.paidValues.trim() === "") return "Say which status word means paid."
  return null
}
export const mappingBody = (f: MappingForm) => ({ statusPath: f.statusPath.trim(), amountPath: f.amountPath.trim(), amountInCents: f.amountInCents, paidValues: f.paidValues.trim(), failedValues: f.failedValues.trim(), refundValues: f.refundValues.trim() })
export const proposalTone = (kind: string): "ok" | "warn" | "bad" | "muted" => kind === "PAID" ? "ok" : kind === "REVIEW" || kind === "REFUND" ? "warn" : kind === "FAILED" ? "bad" : "muted"

export const BODY_CLEARED_NOTE = "The stored body text was cleared after the retention period. The event, its fingerprint, reference and history are kept."

// Applying a matched notification (patch 1024). One person with the apply right; only a proposal to mark a waiting payment as paid; never a refund.
export const APPLY_NOTE = "Applying marks the waiting ticket payment as paid, once, for the amount shown. The provider is asked first, and nothing is applied if it cannot confirm. A refund or reversal is never applied here."
export const canApplyEvent = (ev: Pick<EventRow, "handling">, p: Proposal | null | undefined, hasRight: boolean): boolean => hasRight && ev.handling === "MATCHED" && p?.kind === "PAID"
