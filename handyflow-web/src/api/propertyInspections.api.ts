// Inspection reports and photos (PR-13).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T

export type Cond = "GOOD" | "FAIR" | "POOR" | "DAMAGED" | "NA"
export const COND_LABEL: Record<Cond, string> = { GOOD: "Good", FAIR: "Fair", POOR: "Poor", DAMAGED: "Damaged", NA: "N/A" }
export const TYPE_LABEL: Record<string, string> = { MOVE_IN: "Move-in", MOVE_OUT: "Move-out", ROUTINE: "Routine", MAINTENANCE: "Maintenance" }

export interface ReportRow { id: string; type: string; status: "LEGACY" | "DRAFT" | "SIGNED"; number: string | null; inspectedAt: string; inspectedBy: string | null; overall: string | null; items: number; photos: number }
export interface ItemView { id: string; room: string; item: string; condition: Cond; notes: string | null; estCost: number | null; moveInCondition: Cond | null; worse: boolean }
export interface PhotoView { id: string; number: number; ref: string; itemId: string | null; room: string | null; caption: string | null; byTenant: boolean }
export interface ReportView {
  id: string; unitId: string; leaseId: string | null; type: string; status: "LEGACY" | "DRAFT" | "SIGNED"; number: string | null; inspectedAt: string; inspectedBy: string | null; lessee: string | null
  tenantPresent: boolean | null; tenantRep: string | null; agentName: string | null; electricity: string | null; water: string | null; keysHanded: number | null; notes: string | null; moveInNumber: string | null
  items: ItemView[]; photos: PhotoView[]
}
export interface ItemIn { id?: string; room: string; item: string; condition: Cond; notes?: string; estCost?: number | null }
export interface SaveBody { tenantPresent: boolean | null; tenantRep?: string; agentName?: string; electricity?: string; water?: string; keysHanded?: number | null; notes?: string; items: ItemIn[] }

export const STANDARD_ROOMS: Record<string, string[]> = {
  "Lounge": ["Walls", "Ceiling", "Floor", "Windows", "Doors", "Lights and plugs"],
  "Kitchen": ["Walls", "Floor", "Cupboards", "Sink and taps", "Stove and oven", "Windows"],
  "Bedroom 1": ["Walls", "Floor", "Windows", "Cupboards", "Doors", "Lights and plugs"],
  "Bathroom": ["Walls", "Floor", "Bath or shower", "Toilet", "Basin and taps", "Mirror"],
  "Outside": ["Garden", "Fence or wall", "Parking or garage", "Gate"],
}

export const inspectionApi = {
  list: async (unitId: string) => { const x = d<ReportRow[]>(await apiClient.get(`${B}/units/${unitId}/inspection-reports`)); return Array.isArray(x) ? x : [] },
  create: async (unitId: string, body: { leaseId?: string; type: string; inspectedAt: string; inspectedBy?: string }) => d<{ id: string }>(await apiClient.post(`${B}/units/${unitId}/inspection-reports`, body)),
  get: async (unitId: string, id: string) => d<ReportView>(await apiClient.get(`${B}/units/${unitId}/inspection-reports/${id}`)),
  save: async (unitId: string, id: string, body: SaveBody) => d<ReportView>(await apiClient.put(`${B}/units/${unitId}/inspection-reports/${id}`, body)),
  sign: async (unitId: string, id: string, body: { tenantPresent: boolean; tenantName?: string; agentName: string }) => d<ReportView>(await apiClient.post(`${B}/units/${unitId}/inspection-reports/${id}/sign`, body)),
  remove: async (unitId: string, id: string) => { await apiClient.delete(`${B}/units/${unitId}/inspection-reports/${id}`) },
}
export interface Finding { report: string | null; label: string; condition: Cond; notes: string | null; estCost: number | null; photos: string }
export const findingsApi = { forLease: async (leaseId: string) => { const x = d<Finding[]>(await apiClient.get(`${B}/leases/${leaseId}/inspection-findings`)); return Array.isArray(x) ? x : [] } }

export const reportPaths = {
  photos: (unitId: string, id: string) => `${B}/units/${unitId}/inspection-reports/${id}/photos`,
  pdf: (unitId: string, id: string) => `${B}/units/${unitId}/inspection-reports/${id}/pdf`,
}
export const maintenancePaths = {
  staff: (requestId: string) => `${B}/maintenance/${requestId}/photos`,
  portal: (leaseId: string, requestId: string) => `${B}/portal/leases/${leaseId}/maintenance/${requestId}/photos`,
}
