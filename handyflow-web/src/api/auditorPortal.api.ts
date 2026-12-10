// src/api/auditorPortal.api.ts
import { auditorPortalApiClient as portalApiClient } from "./auditorPortal.client"

export interface AuditorPortalAuthResponse {
  token: string
  portalUserId: string
  email: string
  fullName: string
}

export interface AuditorTenantAccess {
  tenantId: string
  acceptedAt: string
  businessName?: string | null
}

export interface EvidenceItem {
  id: string
  fileName: string
  contentType: string
  fileSizeBytes: number
  evidenceType: string
  status: string
  uploadedByName?: string
  createdAt: string
}

export interface ControlExceptionItem {
  id: string
  sourceModule: string
  controlType: string
  relatedEntityType: string
  relatedEntityId: string
  severity: string
  description: string
  status: string
  detectedAt: string
  resolvedByName?: string | null
  resolvedAt?: string | null
  resolutionNotes?: string | null
}

export interface SharedFindingItem {
  id: string; title: string; description: string | null; rootCause: string | null; recommendation: string | null; managementResponse: string | null
  severity: string; status: string; dueDate: string | null; closedAt: string | null; previouslyClosedAt: string | null; reopenedAt: string | null
  reopenReason: string | null; sharedAt: string | null; sharingReason: string | null
}

export const auditorPortalApi = {
  login: (body: { email: string; password: string }) =>
    portalApiClient.post("/api/v1/auditor/portal/auth/login", body).then(r => r.data as AuditorPortalAuthResponse),
  /** Take up a further invite with an account you already have. Must be signed in. */
  acceptInvite: (inviteToken: string) =>
    portalApiClient.post("/api/v1/auditor/portal/auth/accept-invite", { inviteToken }).then(r => r.data as { tenantId: string; engagementId: string | null }),
  register: (body: { inviteToken: string; password: string; fullName: string }) =>
    portalApiClient.post("/api/v1/auditor/portal/auth/register", body).then(r => r.data as AuditorPortalAuthResponse),
  getMyTenants: () =>
    portalApiClient.get("/api/v1/auditor/portal/tenants").then(r => r.data as AuditorTenantAccess[]),
  getEvidence: (tenantId: string) =>
    portalApiClient.get(`/api/v1/auditor/portal/tenants/${tenantId}/evidence`).then(r => r.data as EvidenceItem[]),
  getControlExceptions: (tenantId: string) =>
    portalApiClient.get(`/api/v1/auditor/portal/tenants/${tenantId}/control-exceptions`).then(r => r.data as ControlExceptionItem[]),
  getSharedFindings: (tenantId: string) =>
    portalApiClient.get(`/api/v1/auditor/portal/tenants/${tenantId}/internal-audit-findings`).then(r => r.data as SharedFindingItem[]),
}
