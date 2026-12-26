// src/hooks/useMyAccess.ts
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../api/client'
import type { MyAccess } from '../navigation/access'

export const MY_ACCESS_QUERY_KEY = ['my-access'] as const

export async function fetchMyAccess(): Promise<MyAccess> {
  return (await apiClient.get('/api/v1/me/access')).data
}

/** Kept for a minute, as long as the server keeps its own answer. */
export function useMyAccess(): { access: MyAccess | undefined; isLoading: boolean } {
  const { data, isLoading } = useQuery<MyAccess>({ queryKey: MY_ACCESS_QUERY_KEY, queryFn: fetchMyAccess, staleTime: 60_000 })
  // A mocked client in another page's test may answer with something else.
  return { access: Array.isArray(data?.modules) ? data : undefined, isLoading }
}
