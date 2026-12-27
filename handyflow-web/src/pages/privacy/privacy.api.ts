// src/pages/privacy/privacy.api.ts — server: DataRightsController. The company is always the one of the sign-in.
import { apiClient } from '../../api/client'

export interface Look { module: string | null; path: string; times: number; first: string; last: string; refused: string | null }
export interface Visit { id: string; emergency: boolean; staff: string; approvedBy: string | null; ticket: string | null; reason: string | null; modules: string[]; shows: string[]; from: string; until: string | null; ended: string | null; open: boolean; told: string | null; review: string | null; looks: Look[] }
export interface Allowed { id: string; shows: Kind; until: string; by: string | null; at: string; open: boolean }
export type Kind = 'HEALTH' | 'PAYROLL' | 'IDENTITY'
export interface Export { id: string; state: 'WAITING' | 'RUNNING' | 'READY' | 'FAILED' | 'EXPIRED'; askedBy: string | null; askedAt: string; finishedAt: string | null; expiresAt: string | null; size: number | null; sha256: string | null; records: number | null; files: number | null; problem: string | null; downloads: number }
export interface Closure { state: 'ASKED' | 'WAITING' | 'CANCELLED' | 'CLOSED'; askedBy: string | null; askedAt: string; reason: string | null; confirmedBy: string | null; closesAt: string | null; cancelledBy: string | null; cancelledAt: string | null; onlyOwner: boolean; youMayConfirm: boolean }
export interface Feature { about: { key: string; name: string; module: string; purpose: string; sends: string; provider: string; country: string }; on: boolean; changedBy: string | null; changedAt: string | null; asked30Days: number }
export interface Call { id: string; at: string; feature: string; person: string | null; recordType: string | null; recordId: string | null; provider: string; model: string; outcome: 'ANSWERED' | 'FAILED' | 'REFUSED'; removed: number }
export interface Notice { number: number; title: string; message: string; toldAt: string }

const P = '/api/v1/privacy'
const get = async <T,>(path: string) => (await apiClient.get(P + path)).data as T
export const KEY = 'privacy'
export const privacyApi = {
  visits: (before?: string) => get<Visit[]>(`/support-access${before ? `?before=${encodeURIComponent(before)}` : ''}`),
  end: (id: string) => apiClient.post(`${P}/support-access/${id}/end`),
  allowed: () => get<Allowed[]>('/support-visibility'),
  allow: (kind: Kind, hours: number) => apiClient.put(`${P}/support-visibility/${kind}`, { hours }),
  hide: (kind: Kind) => apiClient.delete(`${P}/support-visibility/${kind}`),
  exports: () => get<Export[]>('/exports'),
  askExport: () => apiClient.post(`${P}/exports`),
  link: async (id: string) => (await apiClient.post(`${P}/exports/${id}/link`)).data.path as string,
  closure: () => get<Closure | null>('/closure'),
  askClosure: (companyName: string, reason: string) => apiClient.post(`${P}/closure`, { companyName, reason }),
  confirmClosure: (companyName: string) => apiClient.post(`${P}/closure/confirm`, { companyName }),
  stopClosure: () => apiClient.delete(`${P}/closure`),
  ai: () => get<Feature[]>('/ai'),
  turn: (key: string, on: boolean) => apiClient.put(`${P}/ai/${key}`, { on }),
  calls: (cursor?: string) => get<{ items: Call[]; nextCursor: string | null }>(`/ai/calls${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ''}`),
  notices: () => get<Notice[]>('/notices'),
}
