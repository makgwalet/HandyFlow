// src/pages/settings/apiKeys.logic.ts
//
// Platform API keys (owner decision 0800): wording, tones and the checks the screen makes before it asks the server. The server checks again.
// A key's secret is shown once, when the key is made or replaced, and is never kept on this screen after it is closed.
export const API_KEYS_URL = "/api/v1/platform/api-keys"

export interface KeyView {
  id: string; name: string; integration: string; environment: string; keyId: string; permissions: string[]; highRisk: boolean
  status: string; expiresAt?: string | null; createdBy?: string | null; createdAt?: string | null; approvedBy?: string | null; approvedAt?: string | null
  revokedAt?: string | null; revokeReason?: string | null; lastUsedAt?: string | null; rotatedFrom?: string | null
}
export interface CreatedKey { key: KeyView; secret: string }
export interface KeyEvent { event: string; actorId?: string | null; detail?: string | null; at?: string | null }
export interface KeyAccess { method: string; path: string; outcome: string; at?: string | null; remoteIp?: string | null }

export const NAME_MIN = 3, NAME_MAX = 80, REASON_MIN = 5, MAX_PERMISSIONS_HINT = 100
const INTEGRATION = /^[a-z][a-z0-9-]{1,59}$/
const PERMISSION = /^[A-Z][A-Z0-9_]{2,63}$/

/** The state shown for a key: an active key past its expiry is "Expired" whatever the stored status says. */
export function keyState(k: Pick<KeyView, "status" | "expiresAt">, now: number = Date.now()): { label: string; tone: "ok" | "warn" | "bad" | "muted" } {
  if (k.status === "REVOKED") return { label: "Revoked", tone: "muted" }
  if (k.status === "PENDING_APPROVAL") return { label: "Waiting for a second person", tone: "warn" }
  if (k.expiresAt && Date.parse(k.expiresAt) <= now) return { label: "Expired", tone: "bad" }
  if (k.status === "ACTIVE") return { label: "Active", tone: "ok" }
  return { label: k.status.toLowerCase().replace(/_/g, " "), tone: "muted" }
}

/** Whether a key can still be replaced or revoked. A revoked key cannot be rotated. */
export const canRotate = (k: Pick<KeyView, "status">) => k.status !== "REVOKED"
export const canRevoke = (k: Pick<KeyView, "status">) => k.status !== "REVOKED"
export const canApprove = (k: Pick<KeyView, "status">) => k.status === "PENDING_APPROVAL"

/** The permission names typed in the box: split on spaces, commas and new lines; empty ones dropped; kept in the order typed. */
export function parsePermissions(text: string): string[] {
  return text.split(/[\s,;]+/).map(s => s.trim()).filter(Boolean)
}

/** A permission the person could give a key: one they hold themselves. Sensitive ones need an expiry and a second person's approval. */
export interface Grantable { name: string; description?: string | null; highRisk: boolean }

/** Adds or removes one permission name in the typed list, keeping the order and never listing a name twice. */
export function togglePermission(text: string, name: string): string {
  const list = parsePermissions(text)
  return (list.includes(name) ? list.filter(p => p !== name) : [...list, name]).join("\n")
}

/** The list narrowed by what was typed in the search box (name or description, any case). */
export function filterGrantable(list: Grantable[], query: string): Grantable[] {
  const q = query.trim().toLowerCase()
  return q ? list.filter(g => g.name.toLowerCase().includes(q) || (g.description ?? "").toLowerCase().includes(q)) : list
}

/** Whether any chosen permission makes the key sensitive. */
export function chosenSensitive(text: string, list: Grantable[]): boolean {
  const chosen = new Set(parsePermissions(text))
  return list.some(g => g.highRisk && chosen.has(g.name))
}

export interface CreateForm { name: string; integration: string; environment: string; permissions: string; expiresOn: string }
export const EMPTY_FORM: CreateForm = { name: "", integration: "", environment: "LIVE", permissions: "", expiresOn: "" }

/** The end of the chosen day in South African time, as the instant sent to the server; empty for no expiry. */
export function expiryInstant(day: string): string | undefined {
  return /^\d{4}-\d{2}-\d{2}$/.test(day) ? `${day}T23:59:59+02:00` : undefined
}

/** Why a key cannot be made yet, in plain words, or null. */
export function createProblem(f: CreateForm, now: number = Date.now(), grantable: Grantable[] = []): string | null {
  const n = f.name.trim().length
  if (n < NAME_MIN || n > NAME_MAX) return `Give the key a name of ${NAME_MIN} to ${NAME_MAX} characters.`
  if (!INTEGRATION.test(f.integration.trim())) return "Integration: lower-case letters, digits and dashes, starting with a letter (for example shop-sync)."
  if (f.environment !== "LIVE" && f.environment !== "TEST") return "Choose Live or Test."
  const perms = parsePermissions(f.permissions)
  if (perms.length === 0) return "A key needs at least one permission. There is no default and no wildcard."
  if (perms.length > MAX_PERMISSIONS_HINT) return `A key can hold at most ${MAX_PERMISSIONS_HINT} permissions.`
  for (const p of perms) {
    if (p.includes("*") || p.includes("%") || p.includes("?")) return "Wildcard permissions are not allowed."
    if (!PERMISSION.test(p)) return `'${p}' is not a permission name (capital letters, digits and underscores).`
    if (p.startsWith("PLATFORM_API_KEYS")) return "A key can never hold a key-management right."
  }
  if (new Set(perms).size !== perms.length) return "A permission is listed twice."
  if (f.expiresOn) {
    const at = expiryInstant(f.expiresOn)
    if (!at) return "Choose the expiry as a date."
    if (Date.parse(at) <= now) return "The expiry must be in the future."
  } else if (chosenSensitive(f.permissions, grantable)) return "A key with sensitive permissions must expire; set an expiry date."
  return null
}

export const reasonProblem = (r: string) => r.trim().length < REASON_MIN ? "Give a reason, so it can be explained later." : null

const OUTCOME: Record<string, string> = {
  OK: "Let in", WRONG_SECRET: "Refused: wrong key", NOT_ACTIVE: "Refused: key not active", WRONG_ENVIRONMENT: "Refused: wrong environment",
  HARD_LIMIT: "Refused: a part no key may reach", NOT_REGISTERED: "Refused: not a route this integration may call",
  COMPANY_READ_ONLY: "Refused: company is read-only", COMPANY_BLOCKED: "Refused: company is not active",
}
export const outcomeLabel = (o: string) => OUTCOME[o] ?? o.toLowerCase().replace(/_/g, " ")
export const outcomeOk = (o: string) => o === "OK"

const EVENT: Record<string, string> = {
  CREATED: "Created", APPROVED: "Approved", ROTATED: "Replaced with a new key", REVOKED: "Revoked",
}
export const eventLabel = (e: string) => EVENT[e] ?? e.toLowerCase().replace(/_/g, " ")

/** How the note under the list reads: whether keys can be used at all is a server setting this screen cannot see. */
export const KEYS_NOTE = "A key signs a machine in as this company with only the permissions listed. Whether keys are accepted at all, and which endpoints each integration may call, are set by the person who runs the server. Payroll, payments, ledger, users and settings can never be reached by a key."
export const SENSITIVE_NOTE = "Sensitive permissions (money, people, administration): the key must expire and waits for a second person to approve it before it works."
export const SECRET_NOTE = "Copy this key now and keep it in your secrets store. It is not shown again, and nobody at HandyFlow can show it to you."
