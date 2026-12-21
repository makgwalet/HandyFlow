// src/pages/complianceservices/ClientCustomerLink.tsx
//
// A client can only be invoiced once it is linked to a customer in CRM. Shown on a client that has no link: add the client
// to CRM as a new customer, or pick an existing customer to link.
import { useState } from "react"
import { useMutation, useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"

interface Option { id: string; name: string }
const unwrap = <T,>(r: { data: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const errText = (e: unknown): string => {
  const x = e as { response?: { data?: { message?: string } }; message?: string }
  return x?.response?.data?.message ?? x?.message ?? "Something went wrong"
}
const ghost: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "transparent", color: "var(--hf-text-muted)", fontSize: 12, cursor: "pointer" }

export default function ClientCustomerLink({ clientId, onLinked }: { clientId: string; onLinked: () => void }) {
  const [pick, setPick] = useState("")
  const [error, setError] = useState("")
  const base = `/api/v1/compliance-services/clients/${clientId}/crm-customer`
  const { data: options = [] } = useQuery<Option[]>({
    queryKey: ["crm-customers-for-picker"],
    queryFn: async () => unwrap<Option[]>(await apiClient.get("/api/v1/crm/customers?size=200")),
    retry: false,
  })
  const onError = (e: unknown) => setError(errText(e))
  const onSuccess = () => { setError(""); onLinked() }
  const create = useMutation({ mutationFn: () => apiClient.post(`${base}/create`, {}), onSuccess, onError })
  const link = useMutation({ mutationFn: () => apiClient.post(`${base}/link`, { customerId: pick }), onSuccess, onError })
  const busy = create.isPending || link.isPending

  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: "10px 12px", display: "grid", gap: 8, marginBottom: 14 }}>
      <div style={{ fontSize: 13, color: "var(--hf-text)" }}>This client is not linked to a customer in CRM, so no invoice can be raised for it yet.</div>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <button style={ghost} disabled={busy} onClick={() => create.mutate()}>Add to CRM as a new customer</button>
        {options.length > 0 && (
          <>
            <select aria-label="Existing customer" value={pick} onChange={e => setPick(e.target.value)}
              style={{ padding: "6px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)" }}>
              <option value="">Or choose an existing customer</option>
              {options.map(o => <option key={o.id} value={o.id}>{o.name}</option>)}
            </select>
            <button style={{ ...ghost, opacity: pick && !busy ? 1 : 0.5 }} disabled={!pick || busy} onClick={() => link.mutate()}>Link</button>
          </>
        )}
      </div>
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text, #c0392b)" }}>{error}</div>}
    </div>
  )
}
