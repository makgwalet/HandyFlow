// src/pages/invoicing/EmailHistoryPanel.tsx
//
// The emails sent about one invoice or quote, how each went, and a button to try again one that could not be delivered.
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Mail, RefreshCw } from "lucide-react"
import { apiClient } from "../../api/client"
import Chip from "../../components/ui/Chip"
import { fmtDate } from "./billing.logic"
import { canAllowAgain, canReportBounce, canRetry, detailLine, itemTone, kindLabel, problemCount, statusLabel, type EmailItem } from "./emailHistory.logic"
import { apiMessage } from "./queries"
import { Btn, panel, sectionTitle } from "./ui"
import { useState } from "react"

export default function EmailHistoryPanel({ docType, docId, canRetryEmails }: { docType: "invoices" | "quotes"; docId: string; canRetryEmails: boolean }) {
  const qc = useQueryClient()
  const key = ["document-emails", docType, docId]
  const [msg, setMsg] = useState("")
  const { data = [] } = useQuery<EmailItem[]>({
    queryKey: key,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/invoicing/${docType}/${docId}/emails`); const body = r.data?.data ?? r.data; return Array.isArray(body) ? (body as EmailItem[]) : [] },
    refetchInterval: q => (Array.isArray(q.state.data) ? (q.state.data as EmailItem[]) : []).some(e => e.status === "PENDING") ? 20_000 : false,
  })
  const retry = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/invoicing/emails/${id}/retry`),
    onSuccess: () => { setMsg(""); qc.invalidateQueries({ queryKey: key }) },
    onError: (e: unknown) => setMsg(apiMessage(e, "The email could not be queued again.")),
  })
  const bounce = useMutation({
    mutationFn: (v: { email: string; clear: boolean }) => v.clear
      ? apiClient.post("/api/v1/invoicing/emails/bounces/clear", { email: v.email })
      : apiClient.post("/api/v1/invoicing/emails/bounces", { email: v.email, kind: "HARD", reason: "Reported by staff: the address could not receive it" }),
    onSuccess: () => { setMsg(""); qc.invalidateQueries({ queryKey: key }) },
    onError: (e: unknown) => setMsg(apiMessage(e, "Could not update the address.")),
  })
  if (data.length === 0) return null
  const bad = problemCount(data)
  return (
    <section style={{ ...panel, padding: 18 }} aria-label="Emails">
      <p style={sectionTitle}>Emails{bad > 0 ? ` · ${bad} not delivered` : ""}</p>
      {msg && <div role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", marginBottom: 8 }}>{msg}</div>}
      <div style={{ display: "grid", gap: 8 }}>
        {data.map(e => (
          <div key={e.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 10, border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 12px" }}>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontWeight: 600, color: "var(--hf-text-primary)", fontSize: 13 }}><Mail size={12} aria-hidden="true" /> {kindLabel(e.kind)} · <span style={{ fontWeight: 400 }}>{fmtDate(e.sentAt ?? e.createdAt)}</span></div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)", overflowWrap: "anywhere" }}>{detailLine(e)}</div>
            </div>
            <span style={{ display: "inline-flex", gap: 8, alignItems: "center" }}>
              <Chip tone={itemTone(e)}>{statusLabel(e)}</Chip>
              {canRetry(e, canRetryEmails) && <Btn small icon={RefreshCw} onClick={() => retry.mutate(e.id)} disabled={retry.isPending} aria-label={`Try again: ${e.subject}`}>Try again</Btn>}
              {canReportBounce(e, canRetryEmails) && <Btn small onClick={() => bounce.mutate({ email: e.to, clear: false })} disabled={bounce.isPending} aria-label={`Report bounce: ${e.subject}`}>Report bounce</Btn>}
              {canAllowAgain(e, canRetryEmails) && <Btn small onClick={() => bounce.mutate({ email: e.to, clear: true })} disabled={bounce.isPending} aria-label={`Allow emails again: ${e.subject}`}>Allow again</Btn>}
            </span>
          </div>))}
      </div>
    </section>
  )
}
