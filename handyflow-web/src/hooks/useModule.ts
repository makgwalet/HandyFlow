// src/hooks/useModule.ts
//
// Module seam step 1: the one web check for "does this tenant have module X?".
// Use it to hide or swap a link, button or panel that crosses into another
// module (e.g. "Open contract" in Earthmoving, the bank-account list in
// Invoicing). It does not replace the server-side check.
//
// Shares the 'tenant-modules-nav' query with the sidebar, so it adds no request.
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../api/client'
import { isModuleOn, type TenantModule } from '../navigation/moduleRules'

export const TENANT_MODULES_QUERY_KEY = ['tenant-modules-nav'] as const

export function useTenantModules(): { rows: TenantModule[]; isLoading: boolean } {
  const { data = [], isLoading } = useQuery<TenantModule[]>({
    queryKey: TENANT_MODULES_QUERY_KEY,
    queryFn: async () => {
      // The real client unwraps ApiResponse; mocked clients in tests may not.
      const d = (await apiClient.get('/api/v1/billing/modules/mine')).data
      return Array.isArray(d) ? d : Array.isArray(d?.data) ? d.data : []
    },
    staleTime: 5 * 60 * 1000,
  })
  return { rows: data, isLoading }
}

/**
 * Whether the tenant has the module. While loading, `on` is true only for
 * always-on and free-core modules, so a paid module's controls stay hidden until known.
 */
export function useModule(moduleKey: string): { on: boolean; isLoading: boolean } {
  const { rows, isLoading } = useTenantModules()
  return { on: isModuleOn(moduleKey, rows), isLoading }
}
