// Every request the area map makes. The server decides who may see or draw what.
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useAgToastMutation } from "./agMutation"
import { toBody, type AreaOutline, type FarmBoundary, type LatLng } from "./agOutlines.logic"

const BASE = "/api/v1/agriculture"

export const outlineKeys = {
  farm: (farmId: string) => ["ag", "area-outlines", farmId] as const,
  boundary: (farmId: string) => ["ag", "farm-boundary", farmId] as const,
}

export function useAreaOutlines(farmId: string, enabled: boolean) {
  return useQuery<AreaOutline[]>({
    queryKey: outlineKeys.farm(farmId), enabled: enabled && !!farmId,
    queryFn: async () => ((await apiClient.get(`${BASE}/farms/${farmId}/area-outlines`)).data ?? []) as AreaOutline[],
  })
}

/** The farm's own outline, or null when none is drawn. */
export function useFarmBoundary(farmId: string, enabled: boolean) {
  return useQuery<FarmBoundary | null>({
    queryKey: outlineKeys.boundary(farmId), enabled: enabled && !!farmId,
    queryFn: async () => ((await apiClient.get(`${BASE}/farms/${farmId}/boundary`)).data ?? null) as FarmBoundary | null,
  })
}

/** Saving or removing an outline refreshes the farm's outlines. The area itself and its typed size are not touched. */
export function useOutlineAction<V>(farmId: string, run: (v: V) => Promise<unknown>, onDone?: () => void) {
  const qc = useQueryClient()
  return useAgToastMutation({
    mutationFn: run,
    onSuccess: () => { void qc.invalidateQueries({ queryKey: outlineKeys.farm(farmId) }); void qc.invalidateQueries({ queryKey: outlineKeys.boundary(farmId) }); onDone?.() },
  })
}

export const outlineApi = {
  save: (areaId: string, corners: LatLng[]) => apiClient.put(`${BASE}/production-areas/${areaId}/outline`, toBody(corners)),
  remove: (areaId: string) => apiClient.delete(`${BASE}/production-areas/${areaId}/outline`),
  saveBoundary: (farmId: string, corners: LatLng[]) => apiClient.put(`${BASE}/farms/${farmId}/boundary`, toBody(corners)),
  removeBoundary: (farmId: string) => apiClient.delete(`${BASE}/farms/${farmId}/boundary`),
}
