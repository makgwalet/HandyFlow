// Pure rules for the public "check a contract" page (CON-07). The page shows status and fingerprints only.

export interface ContractVerification {
  contractNumber: string
  title: string
  status: string
  recordDisposed: boolean
  sentAt?: string | null
  signedAt?: string | null
  terminatedAt?: string | null
  endDate?: string | null
  parties: string[]
  textFingerprint?: string | null
  executedFileSha256?: string | null
  code: string
}

/** Upper-case hex, dashes every four: "3f9a2c1e77b04d1e" -> "3F9A-2C1E-77B0-4D1E". Other characters are dropped. */
export function tidyCode(raw: string): string {
  const hex = raw.toUpperCase().replace(/[^0-9A-F]/g, '').slice(0, 16)
  return hex.replace(/(.{4})(?=.)/g, '$1-')
}

export const looksComplete = (code: string) => code.replace(/-/g, '').length === 16

export type Standing = 'IN_FORCE' | 'NOT_CONCLUDED' | 'ENDED' | 'WITHDRAWN'

export function standing(v: ContractVerification): Standing {
  switch (v.status) {
    case 'SIGNED': return 'IN_FORCE'
    case 'TERMINATED': case 'EXPIRED': case 'ARCHIVED': return 'ENDED'
    case 'WITHDRAWN': return 'WITHDRAWN'
    default: return 'NOT_CONCLUDED'
  }
}

export function headline(v: ContractVerification): string {
  switch (standing(v)) {
    case 'IN_FORCE': return 'This contract is genuine and was signed by every party.'
    case 'ENDED': return v.status === 'TERMINATED'
      ? 'This contract is genuine. It was signed and has since been terminated.'
      : 'This contract is genuine. It was signed and its term has ended.'
    case 'WITHDRAWN': return 'This signing request was withdrawn. The contract was never concluded.'
    default: return 'This contract is genuine but has not been signed by every party yet.'
  }
}

const DATE = new Intl.DateTimeFormat('en-ZA', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'Africa/Johannesburg' })
const DATE_TIME = new Intl.DateTimeFormat('en-ZA', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false, timeZone: 'Africa/Johannesburg' })

export const fmtDate = (iso?: string | null) => (iso ? DATE.format(new Date(iso)) : '')
export const fmtDateTime = (iso?: string | null) => (iso ? `${DATE_TIME.format(new Date(iso))} SAST` : '')

/** SHA-256 hex in groups of eight, as printed on the certificate. */
export const groups = (hex?: string | null) => (hex ? hex.toLowerCase().replace(/(.{8})(?=.)/g, '$1 ') : '')

/** Hex SHA-256 of a file's bytes, using the browser's own crypto. */
export async function sha256Hex(bytes: ArrayBuffer): Promise<string> {
  const d = await crypto.subtle.digest('SHA-256', bytes)
  return Array.from(new Uint8Array(d)).map(b => b.toString(16).padStart(2, '0')).join('')
}

export function fileMatches(fileHash: string, v: ContractVerification): boolean {
  return !!v.executedFileSha256 && fileHash.toLowerCase() === v.executedFileSha256.toLowerCase()
}
