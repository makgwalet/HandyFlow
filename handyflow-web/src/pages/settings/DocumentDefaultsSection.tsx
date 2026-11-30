// src/pages/settings/DocumentDefaultsSection.tsx
//
// The notes a NEW invoice or quote starts with (bank reminder, thank-you, late fees). The editor fills them in, and the person can change
// or clear them for that one document. Documents that already exist are not touched.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { NOTES_MAX, cleanNotes, notesProblem, type DocDefaults } from "../invoicing/docSettings.logic"

const URL = "/api/v1/invoicing/settings/documents"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const area: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, resize: "vertical", boxSizing: "border-box", fontFamily: "inherit", color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }

export default function DocumentDefaultsSection() {
  const qc = useQueryClient()
  const [inv, setInv] = useState("")
  const [quo, setQuo] = useState("")
  const [err, setErr] = useState("")
  const [done, setDone] = useState("")
  const { data } = useQuery<DocDefaults>({
    queryKey: ["document-defaults"], staleTime: 15_000,
    queryFn: async () => { const r = await apiClient.get(URL); return (r.data?.data ?? r.data) as DocDefaults },
  })
  useEffect(() => { if (data) { setInv(data.invoiceNotes ?? ""); setQuo(data.quoteNotes ?? "") } }, [data])

  const problem = notesProblem("The invoice notes", inv) ?? notesProblem("The quote notes", quo)
  const save = useMutation({
    mutationFn: async () => { const r = await apiClient.put(URL, { invoiceNotes: cleanNotes(inv), quoteNotes: cleanNotes(quo) }); return (r.data?.data ?? r.data) as DocDefaults },
    onSuccess: o => { qc.setQueryData(["document-defaults"], o); setErr(""); setDone("Default notes saved. New documents will start with them.") },
    onError: e => { setDone(""); setErr(apiMsg(e, "Could not save the default notes")) },
  })

  if (!data) return <div style={{ color: "var(--hf-text-muted)", fontSize: 13 }}>Loading…</div>
  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
        New invoices and quotes start with these notes. They can be changed or cleared on each document. Leave one empty to start with no notes.
      </div>
      <label style={{ display: "block", fontSize: 13, marginBottom: 12 }}>Notes on new invoices
        <textarea aria-label="Default invoice notes" rows={3} value={inv} onChange={e => setInv(e.target.value)} placeholder="Thank you for your business. Please use the invoice number as your payment reference." style={area} />
        <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{cleanNotes(inv).length} / {NOTES_MAX}</span>
      </label>
      <label style={{ display: "block", fontSize: 13, marginBottom: 12 }}>Notes on new quotes
        <textarea aria-label="Default quote notes" rows={3} value={quo} onChange={e => setQuo(e.target.value)} placeholder="Prices are valid for 30 days. A 50% deposit secures the booking." style={area} />
        <span style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{cleanNotes(quo).length} / {NOTES_MAX}</span>
      </label>
      {problem && <div role="status" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 8 }}>{problem}</div>}
      <button style={btn} disabled={save.isPending || !!problem} onClick={() => save.mutate()}>Save default notes</button>
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginTop: 8 }}>{err}</div>}
      {done && <div role="status" style={{ fontSize: 13, color: "var(--hf-accent-text)", marginTop: 8 }}>{done}</div>}
    </div>
  )
}
