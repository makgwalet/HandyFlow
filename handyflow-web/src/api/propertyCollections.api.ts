// Bank import, debit orders and screening (PR-9).
import { apiClient } from "./client"

const B = "/api/v1/property"
const d = <T,>(r: { data?: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const list = <T,>(r: { data?: unknown }): T[] => { const x = d<unknown>(r); return Array.isArray(x) ? (x as T[]) : [] }

export interface BankLine { id: string; importId: string; lineNo: number; date: string; description: string | null; reference: string | null; amount: number; status: "NEW" | "MATCHED" | "POSTED" | "IGNORED"; leaseId: string | null; lessee: string | null; unit: string | null; confidence: string | null }
export interface ImportResult { importId: string; lines: number; duplicates: number; matched: number; problems: string[] }
export interface DebitOrder { id: string; leaseId: string; lessee: string; unit: string | null; holder: string; bank: string | null; branch: string; accountMasked: string; accountType: string; collectionDay: number; mandateSignedOn: string; status: string }
export interface DebitOrderBody { leaseId: string; holder: string; bank?: string; branch: string; account: string; accountType: string; collectionDay: number; mandateSignedOn: string }
export interface Screening { id: string; leaseId: string | null; applicant: string; provider: string | null; score: number | null; reportRef: string | null; notes: string | null; status: string; createdOn: string; decidedOn: string | null }

export const collectionsApi = {
  upload: async (file: File, bankAccountId?: string) => {
    const f = new FormData(); f.append("file", file)
    return d<ImportResult>(await apiClient.post(`${B}/bank-import`, f, { params: bankAccountId ? { bankAccountId } : {}, headers: { "Content-Type": "multipart/form-data" } }))
  },
  lines: async (status?: string) => list<BankLine>(await apiClient.get(`${B}/bank-lines`, { params: status ? { status } : {} })),
  assign: async (id: string, leaseId: string) => { await apiClient.put(`${B}/bank-lines/${id}/lease`, { leaseId }) },
  ignore: async (id: string) => { await apiClient.post(`${B}/bank-lines/${id}/ignore`) },
  post: async (id: string) => { await apiClient.post(`${B}/bank-lines/${id}/post`) },
  postAll: async (highOnly: boolean) => d<{ posted: number; failed: number }>(await apiClient.post(`${B}/bank-lines/post-all`, null, { params: { highOnly } })),
  debitOrders: async () => list<DebitOrder>(await apiClient.get(`${B}/debit-orders`)),
  addDebitOrder: async (b: DebitOrderBody) => { await apiClient.post(`${B}/debit-orders`, b) },
  debitStatus: async (id: string, status: string) => { await apiClient.put(`${B}/debit-orders/${id}/status`, { status }) },
  screenings: async () => list<Screening>(await apiClient.get(`${B}/screenings`)),
  addScreening: async (b: { leaseId?: string; applicant: string; provider?: string }) => { await apiClient.post(`${B}/screenings`, b) },
  decide: async (id: string, b: { status: string; score?: number; reportRef?: string; notes?: string }) => { await apiClient.put(`${B}/screenings/${id}`, b) },
}
