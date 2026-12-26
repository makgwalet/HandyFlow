// Every request the Job cards screen makes. The server decides who sees what (a worker gets only their own cards), so nothing here filters.
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAgToastMutation } from "./agMutation"
import type { JobCard } from "./agJobCards.logic"

const BASE = "/api/v1/agriculture"

interface Page<T> { content?: T[] }
const rows = <T,>(p: Page<T> | T[] | null | undefined): T[] => (Array.isArray(p) ? p : p?.content ?? [])

export const jobKeys = {
  list: (farmId: string) => ["ag", "job-cards", farmId] as const,
  one: (id: string) => ["ag", "job-card", id] as const,
  photos: (id: string) => ["ag", "job-card-photos", id] as const,
  people: ["ag", "job-card-people"] as const,
}

export interface Person { id: string; firstName?: string; lastName?: string; email?: string }
export const personLabel = (u: Person) => [u.firstName, u.lastName].filter(Boolean).join(" ") || u.email || u.id

export interface Photo { id: string; fileName: string; evidenceType: string; contentType: string; uploadedByName: string | null; uploadedAt: string }

export function useJobCards(farmId: string, status: string, mine: boolean) {
  return useQuery<JobCard[]>({
    queryKey: [...jobKeys.list(farmId), status, mine], enabled: !!farmId,
    queryFn: async () => rows((await apiClient.get(`${BASE}/farms/${farmId}/job-cards`, { params: { size: 200, status: status || undefined, mine: mine || undefined } })).data as Page<JobCard>),
  })
}

export function useJobCard(id: string | null) {
  return useQuery<JobCard>({ queryKey: jobKeys.one(id ?? ""), enabled: !!id, queryFn: async () => (await apiClient.get(`${BASE}/job-cards/${id}`)).data as JobCard })
}

export function usePhotos(id: string | null) {
  return useQuery<Photo[]>({ queryKey: jobKeys.photos(id ?? ""), enabled: !!id, queryFn: async () => ((await apiClient.get(`${BASE}/job-cards/${id}/evidence`)).data ?? []) as Photo[] })
}

/** People a card can be given to. Needs the right to list users, as the farm access screen does; without it the list is empty and the person says so. */
export function usePeople(enabled: boolean) {
  return useQuery<Person[]>({
    queryKey: jobKeys.people, enabled,
    queryFn: async () => { const d = (await apiClient.get("/api/v1/identity/users?size=200")).data; return d?.content ?? d?.data?.content ?? d?.data ?? d ?? [] },
  })
}

/** A change to one card: refresh that card and the list it is in. */
export function useCardAction<V = void>(farmId: string, id: string | null, run: (v: V) => Promise<unknown>) {
  const qc = useQueryClient()
  return useAgToastMutation({
    mutationFn: run,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: jobKeys.list(farmId) })
      if (id) void qc.invalidateQueries({ queryKey: jobKeys.one(id) })
    },
  })
}

export const jobApi = {
  create: (farmId: string, body: unknown) => apiClient.post(`${BASE}/farms/${farmId}/job-cards`, body),
  update: (id: string, body: unknown) => apiClient.put(`${BASE}/job-cards/${id}`, body),
  assign: (id: string, userId: string) => apiClient.post(`${BASE}/job-cards/${id}/assign`, { userId }),
  start: (id: string) => apiClient.post(`${BASE}/job-cards/${id}/start`),
  submit: (id: string, note: string) => apiClient.post(`${BASE}/job-cards/${id}/submit`, { note }),
  approve: (id: string) => apiClient.post(`${BASE}/job-cards/${id}/approve`),
  sendBack: (id: string, reason: string) => apiClient.post(`${BASE}/job-cards/${id}/send-back`, { reason }),
  cancel: (id: string, reason: string) => apiClient.post(`${BASE}/job-cards/${id}/cancel`, { reason }),
  addStep: (id: string, text: string) => apiClient.post(`${BASE}/job-cards/${id}/checklist`, { text }),
  tick: (id: string, itemId: string, done: boolean) => apiClient.patch(`${BASE}/job-cards/${id}/checklist/${itemId}`, { done }),
  addHours: (id: string, body: { workDate: string; hours: number; note?: string }) => apiClient.post(`${BASE}/job-cards/${id}/time`, body),
  removeHours: (id: string, timeId: string) => apiClient.delete(`${BASE}/job-cards/${id}/time/${timeId}`),
  addPhoto: (id: string, file: File) => {
    const form = new FormData(); form.append("file", file)
    return apiClient.post(`${BASE}/job-cards/${id}/evidence`, form, { headers: { "Content-Type": "multipart/form-data" }, params: { evidenceType: "PHOTO" } })
  },
}
