// src/pages/complianceservices/ClientApprovalCard.tsx
//
// Where a client tender stands on the client's own approval. The practice cannot give it: the client's authorised representative approves in the portal. The
// card says who, when, and whether it still applies. If the tender changes after the client approved, the approval ends and they are asked again.
import { useQuery } from "@tanstack/react-query"
import { UserCheck } from "lucide-react"
import { apiClient } from "../../api/client"

interface Entry { id: string; status: string; decidedByName: string; decidedByEmail: string; decidedAt: string; note: string | null; invalidatedReason: string | null }
interface ClientApproval {
  required: boolean; state: "NONE" | "APPROVED" | "REJECTED" | "INVALIDATED"; decidedByName: string | null; decidedAt: string | null; note: string | null
  invalidatedReason: string | null; blockers: string[]; history: Entry[]
}

const unwrap = <T,>(r: { data: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const LABEL: Record<string, string> = { NONE: "Waiting for the client to approve", APPROVED: "Approved by the client", REJECTED: "Rejected by the client", INVALIDATED: "The client must approve again" }

export default function ClientApprovalCard({ tenderId }: { tenderId: string }) {
  const { data } = useQuery<ClientApproval>({
    queryKey: ["cs-tender-client-approval", tenderId],
    queryFn: async () => unwrap<ClientApproval>(await apiClient.get(`/api/v1/compliance-services/tenders/${tenderId}/client-approval`)),
  })
  if (!data) return null
  return (
    <section aria-label="Client approval" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 16 }}>
      <h3 style={{ fontSize: 14, fontWeight: 800, color: "var(--hf-text)", margin: "0 0 4px", display: "flex", alignItems: "center", gap: 8 }}><UserCheck size={15} aria-hidden="true" /> Client approval</h3>
      {!data.required ? (
        <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)", margin: 0 }}>The client's approval is not required for this tender.</p>
      ) : (
        <>
          <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)", margin: "0 0 8px" }}>
            The tender cannot be submitted until the client's authorised representative approves it in the client portal. This cannot be overridden, and it ends if the tender changes afterwards.
          </p>
          <div role="status" style={{ fontSize: 13, fontWeight: 700, color: data.state === "APPROVED" ? "var(--hf-success-text)" : "var(--hf-text)" }}>{LABEL[data.state]}</div>
          {data.state === "APPROVED" && data.decidedByName && <div style={{ fontSize: 12.5, color: "var(--hf-text-secondary)" }}>{data.decidedByName}{data.decidedAt ? `, ${new Date(data.decidedAt).toLocaleString()}` : ""}</div>}
          {data.state === "INVALIDATED" && data.invalidatedReason && <div style={{ fontSize: 12.5, color: "var(--hf-text-secondary)" }}>{data.invalidatedReason}</div>}
          {data.state === "REJECTED" && data.note && <div style={{ fontSize: 12.5, color: "var(--hf-text-secondary)" }}>Their reason: {data.note}</div>}
        </>
      )}
    </section>
  )
}
