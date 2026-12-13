// Which optional contract features an organisation has switched off, and what that hides. Pure, except the hook at the bottom.
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { unwrapOne } from './contractingApi'

export type FeatureMap = Record<string, boolean>

/** Feature names that are switched off. A feature missing from the map counts as on, so a failed or slow lookup hides nothing. */
export function offFeatures(map: FeatureMap | null | undefined): string[] {
  if (!map) return []
  return Object.keys(map).filter(k => map[k] === false).sort()
}

/** Workspace tabs that belong to a switched-off feature. */
export function hiddenWorkspaceTabs(off: readonly string[]): string[] {
  return off.includes('NEGOTIATION') ? ['negotiation'] : []
}

/** The usage figures as table rows: newest month first, one column per counted thing. */
export const USAGE_COLUMNS: { key: string; label: string }[] = [
  { key: 'CONTRACTS_CREATED', label: 'Contracts made' },
  { key: 'SIGNING_REQUESTS', label: 'Signing requests' },
  { key: 'SIGNATURES', label: 'Signatures' },
  { key: 'OTP_SMS', label: 'Codes by SMS' },
  { key: 'OTP_EMAIL', label: 'Codes by email' },
]

export interface UsageRow { month: string; label: string; values: number[] }

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']

export function monthLabel(iso: string): string {
  const m = /^(\d{4})-(\d{2})/.exec(iso)
  if (!m) return iso
  const i = Number(m[2]) - 1
  return i >= 0 && i < 12 ? `${MONTHS[i]} ${m[1]}` : iso
}

export function usageRows(data: Record<string, Record<string, number>> | null | undefined): UsageRow[] {
  if (!data) return []
  return Object.keys(data).sort().reverse().map(month => ({
    month, label: monthLabel(month), values: USAGE_COLUMNS.map(c => Number(data[month]?.[c.key] ?? 0)),
  }))
}

export function useOffFeatures(enabled: boolean): string[] {
  const { data } = useQuery<FeatureMap>({
    queryKey: ['contract-features'],
    enabled,
    staleTime: 5 * 60_000,
    queryFn: async () => unwrapOne<FeatureMap>(await apiClient.get('/api/v1/contracts/features')),
  })
  return offFeatures(data)
}
