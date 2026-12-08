import { apiClient } from "./client"

export interface AuditSettingValues { lowMax: number; mediumMax: number; highMax: number; escalateAfterDays: number; repeatEveryDays: number; firstReviewReminderDay: number }
export interface AuditSettings {
  scoreMin: number; scoreMax: number
  riskBands: { level: string; from: number; to: number }[]
  riskInputs: string[]
  escalateAfterDays: number; firstReviewReminderDay: number; repeatEveryDays: number
  engagementRoles: { key: string; label: string }[]
  values: AuditSettingValues; defaults: AuditSettingValues; custom: boolean
}

const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T

export const auditSettingsApi = {
  get: () => apiClient.get("/api/v1/internal-audit/settings").then(r => unwrap<AuditSettings>(r)),
  save: (v: AuditSettingValues) => apiClient.put("/api/v1/internal-audit/settings", v).then(r => unwrap<AuditSettings>(r)),
  getAccess: () => apiClient.get("/api/v1/internal-audit/settings/access").then(r => unwrap<{ engagementScoping: boolean }>(r)),
  setAccess: (engagementScoping: boolean) => apiClient.put("/api/v1/internal-audit/settings/access", { engagementScoping }).then(r => unwrap<{ engagementScoping: boolean }>(r)),
  getEntityScoping: () => apiClient.get("/api/v1/internal-audit/settings/entity-scoping").then(r => unwrap<{ entityScoping: boolean }>(r)),
  setEntityScoping: (entityScoping: boolean) => apiClient.put("/api/v1/internal-audit/settings/entity-scoping", { entityScoping }).then(r => unwrap<{ entityScoping: boolean }>(r)),
  getGate: () => apiClient.get("/api/v1/internal-audit/settings/fieldwork-gate").then(r => unwrap<{ requireStarted: boolean }>(r)),
  setGate: (requireStarted: boolean) => apiClient.put("/api/v1/internal-audit/settings/fieldwork-gate", { requireStarted }).then(r => unwrap<{ requireStarted: boolean }>(r)),
  getCloseGate: () => apiClient.get("/api/v1/internal-audit/settings/methodology-close-gate").then(r => unwrap<{ requireComplete: boolean }>(r)),
  setCloseGate: (requireComplete: boolean) => apiClient.put("/api/v1/internal-audit/settings/methodology-close-gate", { requireComplete }).then(r => unwrap<{ requireComplete: boolean }>(r)),
  reset: () => apiClient.delete("/api/v1/internal-audit/settings").then(r => unwrap<AuditSettings>(r)),
}
