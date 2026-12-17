// One Idempotency-Key per intended write. The key stays the same for a double-click or a retry of the same form,
// so the server runs the write once and replays the answer; it is renewed after a success, so the next entry is a new write.
import { useRef } from "react"

export function newKey(): string {
  const c = globalThis.crypto as Crypto | undefined
  if (c && typeof c.randomUUID === "function") return c.randomUUID()
  return `k-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`
}

export function useIdempotencyKey() {
  const ref = useRef(newKey())
  return {
    /** The request config to pass as the last argument of apiClient.post. */
    config: () => ({ headers: { "Idempotency-Key": ref.current } }),
    /** The current key itself, for a write that also carries it in its body (a sale carries it as its own id). */
    key: () => ref.current,
    /** Call after a write succeeded, so the next one gets its own key. */
    renew: () => { ref.current = newKey() },
    /**
     * Call when a write failed. If the server answered (a refusal such as "choose a vehicle"), the answer is remembered under the key,
     * so the corrected form must go under a new key. With no answer at all (the network dropped), the same key is kept so a retry is safe.
     */
    afterError: (e: unknown) => { if ((e as { response?: unknown } | null)?.response) ref.current = newKey() },
  }
}
