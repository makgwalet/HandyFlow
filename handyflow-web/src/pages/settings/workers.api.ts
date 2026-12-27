// src/pages/settings/workers.api.ts — field workers, their phones and what phones could not send (server: WorkerAdminController).
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'

export interface Worker { id: string; employeeId: string; name: string; staffNo: string; phone: string | null; status: 'ACTIVE' | 'PAUSED' | 'ENDED'; endsAt: string | null; webToo: boolean; apps: string[]; pinToChoose: boolean; pinLockedUntil: string | null; phones: number; lastDay: string | null }
export interface Phone { id: string; app: string; name: string; model: string | null; shared: boolean; person: string | null; activatedAt: string; lastSeenAt: string; revokedAt: string | null; revokeReason: string | null }
export interface Code { code: string; expiresAt: string; app: string }
export interface Handover { workerId: string; staffNo: string; pin: string | null; code: Code | null }
export interface WorkerOptions { apps: { key: string; name: string; moduleKey: string }[]; employees: { employeeId: string; name: string; employeeNumber: string; jobTitle: string | null; phone: string | null }[] }
export interface Waiting { id: string; app: string; type: string; person: string; phone: string | null; capturedAt: string; receivedAt: string; state: 'SYNCED' | 'CONFLICT'; code: string | null; message: string | null; review: string | null; payload: unknown }
export interface NewWorker { employeeId: string; app: string; staffNo: string | null; phone: string | null; unitIds: string[]; endsAt: string | null }

const W = '/api/v1/workers', D = '/api/v1/devices'
const get = async <T,>(path: string) => (await apiClient.get(path)).data as T
const send = async <T,>(what: Promise<{ data: unknown }>) => (await what).data as T

export const workersApi = {
  add: (w: NewWorker) => send<Handover>(apiClient.post(W, w)),
  resetPin: (id: string) => send<{ pin: string }>(apiClient.post(`${W}/${id}/pin-reset`)),
  code: (id: string, app: string) => send<Code>(apiClient.post(`${W}/${id}/codes`, { app })),
  removeApp: (id: string, app: string, reason: string) => apiClient.post(`${W}/${id}/apps/${app}/take-away`, { reason }),
  sharedCode: (app: string, name: string) => send<Code>(apiClient.post(`${D}/codes`, { app, name })),
  block: (id: string, reason: string) => apiClient.delete(`${D}/${id}`, { data: { reason } }),
  settings: (offlineHours: number) => apiClient.put(`${W}/settings`, { offlineHours }),
  settle: (w: Waiting, again: boolean, note: string) => send<{ state: string; message: string | null }>(apiClient.post(`${W}/reviews/${w.app}/${w.id}`, { again, note })),
}

const list = <T,>(key: string, path: string) => ({ queryKey: ['workers', key], queryFn: async () => { const d = await get<T[]>(path); return Array.isArray(d) ? d : [] } })
export const useWorkers = () => useQuery(list<Worker>('list', W))
export const usePhones = () => useQuery({ ...list<Phone>('phones', D), enabled: usePermission('DEVICE_MANAGE') })
export const useWaiting = () => useQuery({ ...list<Waiting>('reviews', `${W}/reviews`), enabled: usePermission('WORKER_MANAGE') })
export const useWorkerSettings = () => useQuery({ queryKey: ['workers', 'settings'], queryFn: () => get<{ offlineHours: number; most: number }>(`${W}/settings`) })
export const useWorkerOptions = () => useQuery({ queryKey: ['workers', 'options'], queryFn: () => get<WorkerOptions>(`${W}/options`), enabled: usePermission('WORKER_MANAGE') })

/** LOAD_COMPLETE → Load complete */
export const workName = (type: string) => { const s = type.replace(/_/g, ' ').toLowerCase(); return s.charAt(0).toUpperCase() + s.slice(1) }
/** What was filled in, as lines that a person can read. IDs say nothing to anybody. */
export function factsOf(payload: unknown): [string, string][] {
  const out: [string, string][] = []
  const walk = (o: unknown) => {
    if (o && typeof o === 'object') for (const [k, v] of Object.entries(o)) {
      if (v == null || v === '' || /id$/i.test(k)) continue
      if (typeof v === 'object') walk(v)
      else out.push([workName(k.replace(/([A-Z])/g, '_$1')), typeof v === 'boolean' ? (v ? 'Yes' : 'No') : String(v)])
    }
  }
  walk(payload)
  return out
}
