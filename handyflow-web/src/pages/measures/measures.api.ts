// src/pages/measures/measures.api.ts — server: HomeController and MeasureController. The company, the person, the rights and the branches are always those of the sign-in.
import { apiClient } from '../../api/client'

export type Unit = 'COUNT' | 'MONEY' | 'PERCENT' | 'DAYS' | 'LITRES' | 'RAND_A_LITRE'
export type Shown = 'TEXT' | 'DAY' | 'MOMENT' | 'MONEY' | 'NUMBER' | 'PERCENT'
export type FigureState = 'VALUE' | 'NO_DATA' | 'NOT_FOR_BRANCH' | 'TOO_SLOW'
export interface Column { name: string; label: string; shown: Shown }
export interface Definition {
  key: string; module: string; name: string; question: string; source: string; counted: string; kind: 'OPERATIONAL' | 'FINANCIAL' | 'MANAGEMENT' | 'COMPLIANCE'
  unit: Unit; period: 'NOW' | 'RANGE' | 'TO_DATE'; scope: 'DEPOT' | 'BRANCH' | 'WHOLE_COMPANY'; good: 'MORE' | 'LESS' | 'NEITHER'; partName: string | null; oldestFirst: boolean; screen: string; columns: Column[]
}
/** value is text and is null unless the state is VALUE. Nothing recorded is never "0". */
export interface Figure { key: string; state: FigureState; value: string | null; previous: string | null; target: string | null; records: number; parts: { name: string; value: string | null; records: number }[]; note: string | null; from: string | null; to: string; period: string; comparison: string | null }
export interface Place { id: string; name: string; type: string }
export interface Period { key: string; label: string }
export interface Home { from: 'OWN' | 'ROLE' | 'STANDARD'; roles: string[]; period: string; unitId: string | null; today: string; tiles: Figure[]; available: Definition[]; units: Place[]; periods: Period[] }
export interface RolePage { roleId: string; role: string; tiles: string[] | null; mayShow: Choice[] }
export interface Choice { key: string; module: string; name: string }
export interface Line { id: string; day: string; part: string | null; values: Record<string, string | null>; link: string | null }
export interface Page { items: Line[]; nextCursor: string | null; total: number | null }
export interface Report { id: string; measure: string; title: string; from: string; to: string; unit: string | null; part: string | null; state: 'WAITING' | 'RUNNING' | 'READY' | 'REFUSED' | 'FAILED' | 'EXPIRED'; scheduled: boolean; askedAt: string; finishedAt: string | null; expiresAt: string | null; rows: number | null; size: number | null; problem: string | null }
export type Frequency = 'DAILY' | 'WEEKLY' | 'MONTHLY'
export interface Person { id: string; name: string; lastResult: 'SENT' | 'NO_RIGHT' | 'NOT_ACTIVE' | 'NOT_ON_PLAN' | null; lastAt: string | null }
export interface Schedule { id: string; name: string; measure: string; period: string; unitId: string | null; unit: string | null; frequency: Frequency; day: number; active: boolean; nextRun: string; lastRun: string | null; madeBy: string | null; mine: boolean; people: Person[] }
export interface SaveSchedule { name: string; measure: string; period: string; unit: string | null; frequency: Frequency; day: number; active: boolean; people: string[] }
/** What the pickers say. Two days take the place of a named period. */
export interface Pick { period?: string; from?: string; to?: string; unit?: string }

const M = '/api/v1/measures', H = '/api/v1/home'
const get = async <T,>(path: string) => (await apiClient.get(path)).data as T
export const query = (p: Record<string, string | undefined>) => { const s = new URLSearchParams(Object.entries(p).filter((e): e is [string, string] => !!e[1])).toString(); return s ? `?${s}` : '' }

export const HOME = 'home', MEASURES = 'measures', REPORTS = 'measure-reports', SCHEDULES = 'measure-schedules'
export const measuresApi = {
  home: (p: Pick) => get<Home>(`${H}${query({ period: p.period, unit: p.unit })}`),
  saveHome: (tiles: string[]) => apiClient.put(`${H}/layout`, { tiles }),
  forgetHome: () => apiClient.delete(`${H}/layout`),
  roles: () => get<RolePage[]>(`${H}/roles`),
  saveRole: (id: string, tiles: string[]) => apiClient.put(`${H}/roles/${id}`, { tiles }),
  forgetRole: (id: string) => apiClient.delete(`${H}/roles/${id}`),
  all: () => get<Definition[]>(M),
  units: () => get<Place[]>(`${M}/units`),
  one: (key: string, p: Pick) => get<{ definition: Definition; figure: Figure; currency: string }>(`${M}/${key}${query({ ...p })}`),
  records: (key: string, p: Pick, part?: string, cursor?: string) => get<Page>(`${M}/${key}/records${query({ ...p, part, cursor, size: '50' })}`),
  ask: async (key: string, p: Pick, part?: string) => (await apiClient.post(`${M}/${key}/reports`, { ...p, part })).data as Report,
  reports: () => get<Report[]>(`${M}/reports`),
  link: async (id: string) => (await apiClient.post(`${M}/reports/${id}/link`)).data.path as string,
  removeReport: (id: string) => apiClient.delete(`${M}/reports/${id}`),
  schedules: () => get<Schedule[]>(`${M}/schedules`),
  people: (measure: string) => get<Person[]>(`${M}/schedules/people${query({ measure })}`),
  addSchedule: (s: SaveSchedule) => apiClient.post(`${M}/schedules`, s),
  changeSchedule: (id: string, s: SaveSchedule) => apiClient.put(`${M}/schedules/${id}`, s),
  removeSchedule: (id: string) => apiClient.delete(`${M}/schedules/${id}`),
  leaveSchedule: (id: string) => apiClient.post(`${M}/schedules/${id}/leave`),
}
