// src/api/account.api.ts — signing up, signing in, and one's own account. The client unwraps ApiResponse.
import { apiClient } from './client'
import type { AuthResponse } from '../types/auth.types'

export interface LegalDocument { id: string; type: 'TERMS' | 'PRIVACY'; version: number; title: string; body: string; placeholder: boolean; publishedAt: string }
export interface SignupOptions {
  businessTypes: { code: string; label: string; suggested: string[] }[]
  sizeBands: string[]; mostModules: number; trialDays: number
  documents: LegalDocument[]
  marketing: { code: string; wording: string }[]
}
export interface Registration {
  fullName: string; email: string; password: string; businessName: string; phone?: string
  businessType: string; sizeBand: string; moduleKeys: string[]
  acceptedDocuments: string[]; marketing: Record<string, boolean>
}
export type StepState = 'OPEN' | 'DONE' | 'SKIPPED'
export interface SetupItem { key: string; module: string | null; title: string; why: string | null; path: string; must: boolean; state: StepState; seen: boolean; canSkip: boolean; mine: boolean; who: string | null }
export interface SetupChecklist { sizeBand: string | null; items: SetupItem[]; done: number; total: number }

export interface SignInAnswer {
  next: 'SIGNED_IN' | 'CHOOSE_COMPANY' | 'MFA_REQUIRED' | 'MFA_SETUP_REQUIRED'
  session: AuthResponse | null; challengeId: string | null; companies: { slug: string; name: string }[]
}
export interface TwoStepSecret { secret: string; uri: string }
export interface Attention {
  emailVerified: boolean; emailCheckFrom: string | null
  twoStep: { on: boolean; required: boolean; due: string | null; recoveryCodesLeft: number }
  documents: LegalDocument[]
}
export interface Consent { channel: string; wording: string; granted: boolean; since: string | null }

export interface ImportJob {
  id: string; fileName: string; status: 'CHECKED' | 'QUEUED' | 'RUNNING' | 'DONE' | 'STOPPED'; note: string | null
  rows: number; ready: number; errors: number; invited: number; failed: number; seatsLeft: number | null; createdAt: string; finishedAt: string | null
  problems: { line: number; email: string; problem: string }[]
}

const get = async <T,>(url: string) => (await apiClient.get(url)).data as T
const post = async <T,>(url: string, body?: unknown) => (await apiClient.post(url, body)).data as T

export const signupApi = {
  options: () => get<SignupOptions>('/api/v1/onboarding/options'),
  register: (r: Registration) => post<{ session: AuthResponse; checklist: SetupChecklist }>('/api/v1/onboarding/registrations', r),
  checklist: () => get<SetupChecklist>('/api/v1/onboarding/checklist'),
  setStep: async (item: string, state: StepState) => (await apiClient.patch('/api/v1/onboarding/checklist', { item, state })).data as SetupChecklist,
}

export const sessionApi = {
  signIn: (email: string, password: string, companySlug?: string) => post<SignInAnswer>('/api/v1/auth/sessions', { email, password, companySlug }),
  code: (challengeId: string, code: string) => post<AuthResponse>('/api/v1/auth/sessions/mfa', { challengeId, code }),
  setup: (challengeId: string) => post<TwoStepSecret>('/api/v1/auth/sessions/mfa/setup', { challengeId }),
  confirm: (challengeId: string, code: string) => post<{ session: AuthResponse; recoveryCodes: string[] }>('/api/v1/auth/sessions/mfa/confirm', { challengeId, code }),
}

export const legalApi = {
  documents: () => get<LegalDocument[]>('/api/v1/legal/documents'),
  accept: (documentIds: string[]) => post<LegalDocument[]>('/api/v1/legal/acceptances', { documentIds }),
}

export const accountApi = {
  attention: () => get<Attention>('/api/v1/identity/me/attention'),
  sendVerification: () => post<null>('/api/v1/identity/me/verification-email'),
  consents: () => get<Consent[]>('/api/v1/identity/me/marketing-consents'),
  setConsents: async (answers: Record<string, boolean>) => (await apiClient.put('/api/v1/identity/me/marketing-consents', answers)).data as Consent[],
  twoStepSetup: (password: string, code?: string) => post<TwoStepSecret>('/api/v1/identity/me/two-step/setup', { password, code }),
  twoStepConfirm: (code: string) => post<string[]>('/api/v1/identity/me/two-step/confirm', { code }),
  newCodes: (password: string, code: string) => post<string[]>('/api/v1/identity/me/two-step/recovery-codes', { password, code }),
  twoStepOff: (password: string, code: string) => post<null>('/api/v1/identity/me/two-step/off', { password, code }),
}

export const peopleApi = {
  overview: () => get<{ mostRows: number; imports: ImportJob[] }>('/api/v1/people/imports'),
  one: (id: string) => get<ImportJob>(`/api/v1/people/imports/${id}`),
  check: (file: File) => { const f = new FormData(); f.append('file', file); return post<ImportJob>('/api/v1/people/imports', f) },
  start: (id: string) => post<ImportJob>(`/api/v1/people/imports/${id}/start`),
  /** A file, not an answer to unwrap. */
  download: async (path: string, name: string) => {
    const res = await apiClient.get(`/api/v1/people/imports/${path}`, { responseType: 'blob' })
    const url = URL.createObjectURL(res.data as Blob), a = document.createElement('a')
    a.href = url; a.download = name; a.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  },
}

export const ATTENTION_KEY = ['my-attention'] as const
export const CHECKLIST_KEY = ['setup-checklist'] as const
