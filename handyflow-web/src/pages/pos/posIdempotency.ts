// POS wrapper over the shared Idempotency-Key helper.
// The server answers 409 "already being processed" while the first request with a key is still running.
// That is not an answer to the sale itself, so the key must be kept: a later click is then a retry, not a new sale.
import { useIdempotencyKey } from "../fleet/idempotency"

type Key = ReturnType<typeof useIdempotencyKey>

export function isStillProcessing(e: unknown): boolean {
  const r = (e as { response?: { status?: number; data?: unknown } } | null)?.response
  if (!r || r.status !== 409) return false
  const text = typeof r.data === "string" ? r.data : JSON.stringify(r.data ?? "")
  return /already being processed/i.test(text)
}

export function afterPosWriteError(key: Key, e: unknown): void {
  if (isStillProcessing(e)) return
  key.afterError(e)
}
