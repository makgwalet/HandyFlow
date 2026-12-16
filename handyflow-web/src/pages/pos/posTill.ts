// Which till this browser is working at. A counter tablet is not a person, so the choice is kept per browser.
// The server reads it from the X-Pos-Till header and ignores it unless the business has several tills on.

const KEY = "pos.tillId"

export function getStoredTill(): string | null {
  try { return localStorage.getItem(KEY) } catch { return null }
}

export function setStoredTill(id: string | null): void {
  try { if (id) localStorage.setItem(KEY, id); else localStorage.removeItem(KEY) } catch { /* private mode: the choice just is not kept */ }
}

type Config = { headers?: Record<string, string> }

/** Adds the till header to a request config (keeping any headers already there, such as the Idempotency-Key). */
export function withTill(tillId: string | null, config: Config = {}): Config {
  if (!tillId) return config
  return { ...config, headers: { ...(config.headers ?? {}), "X-Pos-Till": tillId } }
}
