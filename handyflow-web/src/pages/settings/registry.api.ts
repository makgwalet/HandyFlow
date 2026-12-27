// src/pages/settings/registry.api.ts — the settings registry (server: SettingsController). Which settings there are, who may change them and what is allowed all come from the server.
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

export type Raw = string | number | boolean | string[] | number[] | null
export type Kind = 'TEXT' | 'LONG_TEXT' | 'EMAIL' | 'PHONE' | 'CHOICE' | 'CHOICES' | 'YES_NO' | 'WHOLE' | 'WHOLE_LIST' | 'DECIMAL' | 'MONEY' | 'PERCENT'
export interface Setting {
  key: string; type: Kind; label: string; help: string | null; unit: string | null; required: boolean; standard: Raw; least: string | null; most: string | null
  choices: { value: string; label: string }[]; perBranch: boolean; sensitive: boolean; reason: boolean; mayChange: boolean
}
export interface Card { key: string; title: string; help: string | null; screen: string | null; settings: Setting[] }
export interface Section { key: string; title: string; module: string | null; readOnly: boolean; cards: Card[] }
export interface Unit { id: string; parentId: string | null; entityId: string | null; type: string; name: string }
export interface Definitions { sections: Section[]; entities: { id: string; name: string }[]; units: Unit[] }

export interface From { place: 'STANDARD' | 'COMPANY' | 'ENTITY' | 'UNIT'; name: string | null }
export interface Booked { id: string; value: Raw; reset: boolean; startsAt: string; by: string | null }
export interface Value { key: string; value: Raw; from: From; own: boolean; without: Raw; withoutFrom: From; version: string; mayChange: boolean; booked: Booked[] }
export interface Values { scope: string; name: string | null; values: Value[] }
export interface Past {
  id: string | null; version: number; kind: 'SET' | 'RESET' | 'FOUND'; state: 'LIVE' | 'BOOKED' | 'CANCELLED' | 'FAILED'; before: Raw; after: Raw; by: string | null
  at: string | null; startsAt: string | null; reason: string | null; note: string | null; now: boolean; mayRestore: boolean
}
export interface Change { key: string; value?: Raw; reset?: true; restore?: number; version: string }
export interface Problem { field: string; code: string; message: string }

const BASE = '/api/v1/settings'
export const COMPANY = 'COMPANY'
const at = (scope: string) => scope === COMPANY ? '' : `?scope=${encodeURIComponent(scope)}`
const data = <T,>(r: { data: { data?: unknown } }) => (r.data?.data ?? r.data) as T

export const settingsApi = {
  save: async (scope: string, body: { changes: Change[]; reason: string | null; startsOn: string | null }) => data<Values>(await apiClient.put(`${BASE}/values${at(scope)}`, body)),
  cancel: (id: string) => apiClient.delete(`${BASE}/booked/${id}`),
}

const none: Definitions = { sections: [], entities: [], units: [] }
export const useDefinitions = () => useQuery({
  queryKey: ['settings', 'definitions'],
  queryFn: async () => { const d = data<Definitions | null>(await apiClient.get(`${BASE}/definitions`)); return Array.isArray(d?.sections) ? d : none },
})
export const useValues = (scope: string) => useQuery({
  queryKey: ['settings', 'values', scope], staleTime: 0,
  queryFn: async () => { const v = data<Values | null>(await apiClient.get(`${BASE}/values${at(scope)}`)); return Array.isArray(v?.values) ? v : { scope, name: null, values: [] } },
})
export const useHistory = (key: string, scope: string) => useQuery({
  queryKey: ['settings', 'history', scope, key], staleTime: 0,
  queryFn: async () => { const h = data<Past[]>(await apiClient.get(`${BASE}/history/${key}${at(scope)}`)); return Array.isArray(h) ? h : [] },
})
