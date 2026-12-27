// src/components/kit.shared.ts — looks and helpers that go with kit.tsx.
import type { CSSProperties } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'

export const unwrap = <T>(r: { data: unknown }) => ((r.data as { data?: unknown } | null)?.data ?? r.data) as T
export const said = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? 'That did not work. Please try again.'
export const when = (d: string | null | undefined) => d ? new Date(d).toLocaleString('en-ZA', { dateStyle: 'medium', timeStyle: 'short' }) : ''
export const card: CSSProperties = { background: '#1A202C', border: '1px solid #2D3748', borderRadius: 10, padding: 16, marginBottom: 14, color: '#E2E8F0', fontSize: 13, lineHeight: 1.55, overflowWrap: 'anywhere' }
export const box: CSSProperties = { width: '100%', boxSizing: 'border-box', background: '#0F141C', color: '#E2E8F0', border: '1px solid #4A5568', borderRadius: 8, padding: 10, font: 'inherit', marginTop: 4 }
export const muted: CSSProperties = { color: '#A0AEC0' }

/** One change. Afterwards everything under `key` is asked for again. */
export function useDo<V = void, R = unknown>(key: string, work: (v: V) => Promise<R>, then?: (r: R) => void) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: work, onSuccess: r => { void qc.invalidateQueries({ queryKey: [key] }); then?.(r) } })
}
