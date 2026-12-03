// The candidate's own portal. Uses the shared portal login (same token store as every other portal) but sends a
// lost session to the candidate sign-in page, not the client one.
import axios from "axios"
import { usePortalAuthStore } from "../store/portalAuth.store"
import type { Consent, ConsentStatement } from "../types/recruitmentAgency.types"

const BASE_URL = import.meta.env.VITE_API_URL || "http://localhost:8080"
const P = "/api/v1/recruitment-agency/portal"

const client = axios.create({ baseURL: BASE_URL, headers: { "Content-Type": "application/json" } })
client.interceptors.request.use(config => {
  const token = usePortalAuthStore.getState().token
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})
client.interceptors.response.use(
  response => (response.data && "data" in response.data ? { ...response, data: response.data.data } : response),
  error => {
    const url = error.config?.url as string | undefined
    const isAuth = url?.includes("/auth/")
    if (error.response?.status === 401 && !isAuth) {
      usePortalAuthStore.getState().logout()
      window.location.href = "/recruitment-agency/candidate-portal/login"
    }
    return Promise.reject(error)
  },
)

export interface CandidateAuth { token: string; portalUserId: string; email: string; fullName: string }
export interface AgencyLink { grantId: string; agencyName: string }
export interface MyProfile {
  grantId: string; agencyName: string; fullName: string; email: string | null; phone: string | null
  currentTitle: string | null; currentEmployer: string | null; skills: string | null; hasCv: boolean
  summary: string | null; city: string | null; province: string | null; willingToRelocate: boolean; noticePeriod: string | null
  expectedSalary: number | null; workAuthorisation: string | null; workPermitExpiresOn: string | null
  highestQualification: string | null; yearsExperience: number | null; linkedinUrl: string | null
}
export interface MyProfileUpdate {
  phone: string; currentTitle: string; currentEmployer: string; skills: string; summary: string; city: string; province: string
  willingToRelocate: boolean; noticePeriod: string; expectedSalary: number | null; workAuthorisation: string
  workPermitExpiresOn: string | null; highestQualification: string; yearsExperience: number | null; linkedinUrl: string
}
export interface MyApplication { id: string; jobTitle: string; status: string; appliedAt: string; updatedAt: string; canWithdraw: boolean }
export interface OpenRole { id: string; title: string; location: string | null; employmentType: string | null; summary: string | null; applied: boolean }
export interface MyErasureRequest { id: string; status: "PENDING" | "COMPLETED" | "REFUSED"; requestedAt: string; decidedAt: string | null; decisionNote: string | null }
export interface MyDataExport { agencyName: string; exportedAt: string; profile: MyProfile; consents: Consent[]; applications: MyApplication[] }

export const recruitmentAgencyCandidateApi = {
  login: (body: { email: string; password: string }) => client.post(`${P}/auth/login`, body).then(r => r.data as CandidateAuth),
  register: (body: { inviteToken: string; password: string; fullName: string }) =>
    client.post(`${P}/auth/candidate/register`, body).then(r => r.data as CandidateAuth),
  acceptInvite: (inviteToken: string) => client.post(`${P}/candidate/accept-invite`, { inviteToken }).then(r => r.data as AgencyLink),
  agencies: () => client.get(`${P}/candidate/agencies`).then(r => r.data as AgencyLink[]),
  profile: (g: string) => client.get(`${P}/candidate/${g}/profile`).then(r => r.data as MyProfile),
  updateProfile: (g: string, body: MyProfileUpdate) =>
    client.put(`${P}/candidate/${g}/profile`, body).then(r => r.data as MyProfile),
  statement: () => client.get(`${P}/candidate/consent-statement`).then(r => r.data as ConsentStatement),
  consents: (g: string) => client.get(`${P}/candidate/${g}/consents`).then(r => r.data as Consent[]),
  giveConsent: (g: string, purpose: string) => client.post(`${P}/candidate/${g}/consents`, { purpose }).then(r => r.data as Consent),
  withdrawConsent: (g: string, id: string, reason: string) =>
    client.post(`${P}/candidate/${g}/consents/${id}/withdraw`, { reason }).then(r => r.data as Consent),
  applications: (g: string) => client.get(`${P}/candidate/${g}/applications`).then(r => r.data as MyApplication[]),
  roles: (g: string) => client.get(`${P}/candidate/${g}/roles`).then(r => r.data as OpenRole[]),
  apply: (g: string, requisitionId: string) => client.post(`${P}/candidate/${g}/roles/${requisitionId}/apply`).then(r => r.data as MyApplication),
  withdrawApplication: (g: string, id: string, reason: string) =>
    client.post(`${P}/candidate/${g}/applications/${id}/withdraw`, { reason }).then(r => r.data as MyApplication),
  uploadCv: (g: string, file: File) => {
    const form = new FormData()
    form.append("file", file)
    return client.post(`${P}/candidate/${g}/cv`, form, { headers: { "Content-Type": "multipart/form-data" } }).then(r => r.data as { fileName: string })
  },
  myErasure: (g: string) => client.get(`${P}/candidate/${g}/erasure-request`).then(r => (r.data && r.data.id ? r.data : null) as MyErasureRequest | null),
  askErasure: (g: string, reason: string) => client.post(`${P}/candidate/${g}/erasure-request`, { reason }).then(r => r.data as MyErasureRequest),
  myData: (g: string) => client.get(`${P}/candidate/${g}/my-data`).then(r => r.data as MyDataExport),
}
