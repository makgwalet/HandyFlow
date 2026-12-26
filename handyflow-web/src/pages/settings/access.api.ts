// src/pages/settings/access.api.ts — who holds which role and why (server: PeopleAccessController).
import { apiClient } from '../../api/client'

export type AssignmentState = 'LIVE' | 'PLANNED' | 'ENDED' | 'TAKEN'
export interface Assignment {
  id: string; roleId: string; role: string; systemKey: string | null; moduleKey: string | null; state: AssignmentState
  givenByName: string | null; givenAt: string; reason: string | null; from: string; until: string | null; approvalLimit: number | null
  takenAt: string | null; takenByName: string | null; takenReason: string | null
  /** Only there; null for the whole company */
  units?: { id: string; name: string }[] | null
}
export interface Source { assignmentId: string; role: string; givenBy: string | null; reason: string | null; until: string | null; approvalLimit: number | null; units?: { id: string; name: string }[] | null }
export interface Right { permission: string; description: string | null; sensitive: boolean; because: Source[] }
export interface Application { key: string; name: string; onPlan: boolean; rights: Right[] }
export interface Check { question: 'ACCOUNT' | 'MEMBERSHIP' | 'APPLICATION' | 'ASSIGNMENT' | 'SCOPE' | 'MODULE_RULE'; ok: boolean | null; detail: string }
export interface Explanation { person: string; permission: string | null; allowed: boolean | null; checks: Check[]; applications: Application[] }
export interface Terms { reason: string; until: string | null; approvalLimit: number | null; /** Empty: the whole company */ unitIds: string[] }

const at = (person: string) => `/api/v1/people/${person}`
export const accessApi = {
  assignments: async (person: string) => (await apiClient.get(`${at(person)}/access`)).data as Assignment[],
  explain: async (person: string, permission?: string) => (await apiClient.get(`${at(person)}/access/explain`, { params: permission ? { permission } : undefined })).data as Explanation,
  give: (person: string, g: Terms & { roleId: string; from: string | null }) => apiClient.post(`${at(person)}/assignments`, g),
  change: (person: string, id: string, t: Terms) => apiClient.put(`${at(person)}/assignments/${id}`, t),
  take: (person: string, id: string, reason: string) => apiClient.post(`${at(person)}/assignments/${id}/take-away`, { reason }),
  end: (person: string, reason: string, when: string | null) => apiClient.post(`${at(person)}/end`, { reason, at: when }),
}

/** Dates are chosen as days: a role starts when its first day does and ends when its last day is over, by the clock of this device. */
export const startOf = (day: string) => day ? new Date(`${day}T00:00:00`).toISOString() : null
export const endOf = (day: string) => { if (!day) return null; const d = new Date(`${day}T00:00:00`); d.setDate(d.getDate() + 1); return d.toISOString() }
/** The last day that an end moment covers. */
export const lastDay = (iso: string | null) => { if (!iso) return ''; const d = new Date(new Date(iso).getTime() - 1); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}` }
export const amountOf = (typed: string) => { const s = typed.replace(/[\s,]/g, ''); return s === '' ? null : Number(s) }
