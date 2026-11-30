// src/pages/settings/ApprovalSection.tsx
//
// The invoice total from which a draft needs approval from someone else before it is issued. Empty means no approval.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { limitError, limitPayload, readLimit } from "../invoicing/invoiceApproval.logic"

const URL = "/api/v1/invoicing/settings/approval"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const input: React.CSSProperties = { width: 180, padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }

export default function ApprovalSection() {
  const qc = useQueryClient()
  const [text, setText] = useState("")
  const [err, setErr] = useState("")
  const [done, setDone] = useState("")
  const { data, isSuccess } = useQuery<number | null>({
    queryKey: ["invoice-approval-limit"], staleTime: 15_000,
    queryFn: async () => { const r = await apiClient.get(URL); return readLimit(r.data?.data ?? r.data) },
  })
  useEffect(() => { if (isSuccess) setText(data == null ? "" : String(data)) }, [data, isSuccess])
  const save = useMutation({
    mutationFn: async () => { const r = await apiClient.put(URL, limitPayload(text)); return readLimit(r.data?.data ?? r.data) },
    onSuccess: v => { qc.setQueryData(["invoice-approval-limit"], v); setErr(""); setDone(v == null ? "Saved. Invoices are issued without approval." : "Saved. Larger invoices now wait for approval.") },
    onError: e => { setDone(""); setErr(apiMsg(e, "Could not save the approval limit")) },
  })
  const submit = () => { const m = limitError(text); if (m) { setDone(""); setErr(m) } else { setErr(""); save.mutate() } }
  if (!isSuccess) return <div style={{ color: "var(--hf-text-muted)", fontSize: 13 }}>Loading…</div>
  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
        A draft invoice at or above this total needs someone with approval rights to approve it before it can be issued. Approving it issues it. Leave empty to issue every invoice without approval.
      </div>
      <label style={{ display: "block", fontSize: 13, marginBottom: 12 }}>Approval needed from (R, including VAT)
        <div><input aria-label="Approval limit" inputMode="decimal" value={text} onChange={e => setText(e.target.value)} placeholder="No approval" style={input} /></div>
      </label>
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginBottom: 10 }}>{err}</div>}
      {done && <div role="status" style={{ fontSize: 13, color: "var(--hf-accent-text)", marginBottom: 10 }}>{done}</div>}
      <button onClick={submit} disabled={save.isPending} style={btn}>{save.isPending ? "Saving..." : "Save approval limit"}</button>
    </div>
  )
}
